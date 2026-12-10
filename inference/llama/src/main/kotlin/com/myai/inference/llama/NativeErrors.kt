package com.myai.inference.llama

import com.myai.core.inference.InferenceError

/** Must match enum ErrorCode in cpp/engine_core.h. */
object NativeCodes {
    const val NONE = 0
    const val CANCELLED = 1
    const val PROMPT_TOO_LONG = 2
    const val OUT_OF_MEMORY = 3
    const val INVALID_MODEL = 4
    const val FAILED = 5
    const val NO_VISION = 6
    const val IMAGE_FAILED = 7
}

data class NativeError(val code: Int, val message: String)

/** Turns a native error into the shared [InferenceError] type. Pure function, unit-tested. */
object NativeErrorMapper {
    private val oomMarkers = listOf("out of memory", "failed to allocate", "bad_alloc", "cannot allocate", "alloc failed")
    private val archMarkers = listOf("unknown model architecture", "unknown architecture", "unsupported architecture")

    fun toInferenceError(e: NativeError): InferenceError {
        val text = e.message.trim()
        val lower = text.lowercase()
        return when (e.code) {
            NativeCodes.PROMPT_TOO_LONG -> InferenceError.Unsupported(
                "This chat is too long for the context window. Start a new chat or raise the context size in Settings.",
            )
            NativeCodes.OUT_OF_MEMORY -> InferenceError.OutOfMemory(
                text.ifBlank { "the phone ran out of memory. Close other apps or choose a smaller model." },
            )
            NativeCodes.INVALID_MODEL -> InferenceError.Unsupported(
                text.ifBlank { "This file is not a usable GGUF model." },
            )
            NativeCodes.NO_VISION -> InferenceError.Unsupported(
                text.ifBlank { "This model cannot look at images (no vision file loaded)." },
            )
            NativeCodes.IMAGE_FAILED -> InferenceError.Unsupported(
                text.ifBlank { "The image could not be processed. Try a smaller or different picture." },
            )
            NativeCodes.CANCELLED -> InferenceError.Unknown("Generation was cancelled.")
            else -> when {
                oomMarkers.any { lower.contains(it) } -> InferenceError.OutOfMemory(text)
                archMarkers.any { lower.contains(it) } -> InferenceError.Unsupported(
                    "This model's architecture is not supported by the llama.cpp version inside the app. " +
                        "Try a different model, or update the app.",
                )
                else -> InferenceError.Unknown(
                    text.ifBlank { "The offline engine failed. The model file may be corrupt or unsupported." },
                )
            }
        }
    }
}
