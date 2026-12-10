package com.myai.inference.llama

import javax.inject.Inject
import javax.inject.Singleton

/** Everything [LlamaEngine] needs from native code. The real implementation is JNI; tests use a fake. */
interface LlamaNative {
    /** Returns a model handle, or 0 (then see [lastError]). */
    fun loadModel(path: String): Long
    fun freeModel(model: Long)
    fun modelInfo(model: Long): ModelMeta?
    fun lastError(): NativeError
    fun formatPrompt(model: Long, roles: List<String>, contents: List<String>): String

    /** Cheap. Returns a session handle or 0 (then see [lastError]). */
    fun createSession(
        model: Long,
        prompt: String,
        nCtx: Int,
        nThreads: Int,
        temperature: Float,
        topP: Float,
        seed: Int,
        maxNew: Int,
    ): Long

    /** Heavy, interruptible with [cancel]. False means failure or cancellation (see [lastError]). */
    fun prefill(session: Long): Boolean

    /** Next chunk of complete text, or null when generation has ended. */
    fun next(session: Long): String?

    /** [promptTokens, generatedTokens]. */
    fun stats(session: Long): IntArray

    /** [NativeCodes.NONE] after a normal end; otherwise why it stopped (details in [lastError]). */
    fun status(session: Long): Int

    /** Safe from any thread while the session is alive. */
    fun cancel(session: Long)
    fun free(session: Long)

    // ---- image understanding (defaults = "not supported", so fakes written before it keep compiling) ----

    /** Loads the vision projector of [model]. False means failure (see [lastError]); text keeps working. */
    fun loadMmproj(model: Long, path: String, nThreads: Int): Boolean = false

    /** True only when a projector is loaded and it can read images. */
    fun supportsVision(model: Long): Boolean = false

    /** Text that stands for one image in a prompt. Empty = this build cannot read images. */
    fun mediaMarker(): String = ""

    /** Attaches image files to a session. The prompt must hold exactly one [mediaMarker] per path, in order. */
    fun setImages(session: Long, paths: List<String>): Boolean = paths.isEmpty()
}

@Singleton
class JniLlamaNative @Inject constructor() : LlamaNative {
    override fun loadModel(path: String): Long = LlamaBridge.nativeLoadModel(path.toByteArray(Charsets.UTF_8))

    override fun freeModel(model: Long) = LlamaBridge.nativeFreeModel(model)

    override fun modelInfo(model: Long): ModelMeta? =
        LlamaBridge.nativeModelInfo(model)?.takeIf { it.size >= 7 }?.let {
            ModelMeta(
                nCtxTrain = it[0], nLayer = it[1], nEmbd = it[2], nHead = it[3],
                nHeadKv = it[4], sizeBytes = it[5], nParams = it[6],
            )
        }

    override fun lastError(): NativeError = NativeError(
        LlamaBridge.nativeLastErrorCode(),
        String(LlamaBridge.nativeLastError(), Charsets.UTF_8),
    )

    override fun formatPrompt(model: Long, roles: List<String>, contents: List<String>): String {
        val bytes = LlamaBridge.nativeFormatPrompt(
            model,
            roles.map { it.toByteArray(Charsets.UTF_8) }.toTypedArray(),
            contents.map { it.toByteArray(Charsets.UTF_8) }.toTypedArray(),
        ) ?: throw IllegalStateException("The prompt could not be built.")
        return String(bytes, Charsets.UTF_8)
    }

    override fun createSession(
        model: Long, prompt: String, nCtx: Int, nThreads: Int,
        temperature: Float, topP: Float, seed: Int, maxNew: Int,
    ): Long = LlamaBridge.nativeCreateSession(
        model, prompt.toByteArray(Charsets.UTF_8), nCtx, nThreads, temperature, topP, seed, maxNew,
    )

    override fun prefill(session: Long): Boolean = LlamaBridge.nativePrefill(session)

    override fun next(session: Long): String? = LlamaBridge.nativeNext(session)?.let { String(it, Charsets.UTF_8) }

    override fun stats(session: Long): IntArray = LlamaBridge.nativeStats(session) ?: intArrayOf(0, 0)

    override fun status(session: Long): Int = LlamaBridge.nativeStatus(session)

    override fun cancel(session: Long) = LlamaBridge.nativeCancel(session)

    override fun free(session: Long) = LlamaBridge.nativeFree(session)

    override fun loadMmproj(model: Long, path: String, nThreads: Int): Boolean =
        LlamaBridge.nativeLoadMmproj(model, path.toByteArray(Charsets.UTF_8), nThreads)

    override fun supportsVision(model: Long): Boolean = LlamaBridge.nativeSupportsVision(model)

    override fun mediaMarker(): String = LlamaBridge.nativeMediaMarker()?.let { String(it, Charsets.UTF_8) }.orEmpty()

    override fun setImages(session: Long, paths: List<String>): Boolean =
        LlamaBridge.nativeSetImages(session, paths.map { it.toByteArray(Charsets.UTF_8) }.toTypedArray())
}
