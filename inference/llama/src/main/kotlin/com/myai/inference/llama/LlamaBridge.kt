package com.myai.inference.llama

/**
 * Thin JNI surface (implemented in cpp/jni_bridge.cpp). All strings cross the boundary as UTF-8 byte arrays.
 * Do not call this directly: use [LlamaNative], which the engine depends on (and tests replace with a fake).
 *
 * Lifecycle: model = nativeLoadModel -> N x (session = nativeCreateSession -> nativePrefill -> nativeNext... ->
 * nativeFree) -> nativeFreeModel. nativeCancel may be called from any thread while the session is alive;
 * every other call must come from the single inference thread.
 */
object LlamaBridge {
    init {
        System.loadLibrary("myai_llama")
    }

    external fun nativeLoadModel(path: ByteArray): Long
    external fun nativeFreeModel(model: Long)

    /** [nCtxTrain, nLayer, nEmbd, nHead, nHeadKv, sizeBytes, nParams], or null. */
    external fun nativeModelInfo(model: Long): LongArray?
    external fun nativeLastErrorCode(): Int
    external fun nativeLastError(): ByteArray
    external fun nativeFormatPrompt(model: Long, roles: Array<ByteArray>, contents: Array<ByteArray>): ByteArray?

    external fun nativeCreateSession(
        model: Long,
        prompt: ByteArray,
        nCtx: Int,
        nThreads: Int,
        temperature: Float,
        topP: Float,
        seed: Int,
        maxNew: Int,
    ): Long

    external fun nativePrefill(session: Long): Boolean
    external fun nativeNext(session: Long): ByteArray?
    external fun nativeStats(session: Long): IntArray?
    external fun nativeStatus(session: Long): Int
    external fun nativeCancel(session: Long)
    external fun nativeFree(session: Long)
}
