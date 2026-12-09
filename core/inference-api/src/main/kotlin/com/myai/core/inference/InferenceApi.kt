package com.myai.core.inference

import com.myai.core.model.GenerationStats
import com.myai.core.model.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Keys used for Hilt map multibinding of engines. */
object EngineKeys {
    const val LOCAL = "LOCAL_GGUF"
    const val REMOTE = "REMOTE"
}

data class ChatTurn(
    val role: Role,
    val text: String,
    val imagePaths: List<String> = emptyList(),
)

data class GenerationParams(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val maxNewTokens: Int = 512,
    val contextWindow: Int = 2048,
    val stopSequences: List<String> = emptyList(),
)

data class GenerationRequest(
    val modelId: String,
    val turns: List<ChatTurn>,
    val params: GenerationParams,
)

sealed interface GenerationEvent {
    data class Token(val text: String) : GenerationEvent
    data class Done(val stats: GenerationStats) : GenerationEvent
    data class Failed(val error: InferenceError) : GenerationEvent
}

sealed interface InferenceError {
    data object NoModel : InferenceError
    data object ModelNotLoaded : InferenceError
    data class OutOfMemory(val detail: String) : InferenceError
    data class Network(val detail: String) : InferenceError
    data class RateLimited(val retryAfterSec: Int?) : InferenceError
    data class Auth(val detail: String) : InferenceError
    data class Unsupported(val detail: String) : InferenceError
    data class Unknown(val detail: String) : InferenceError
}

/** Human-readable text for any [InferenceError]. */
fun InferenceError.userMessage(): String = when (this) {
    InferenceError.NoModel -> "No model selected. Open Models and import a .gguf file first."
    InferenceError.ModelNotLoaded -> "The model is not loaded."
    is InferenceError.OutOfMemory -> "Not enough memory: $detail"
    is InferenceError.Network -> "Network error: $detail"
    is InferenceError.RateLimited -> "The server is rate-limiting requests. Try again later."
    is InferenceError.Auth -> "The server rejected the credentials: $detail"
    is InferenceError.Unsupported -> detail
    is InferenceError.Unknown -> detail
}

class InferenceException(val error: InferenceError) : Exception(error.userMessage())

data class EngineCapabilities(
    val supportsImages: Boolean,
    val supportsStreaming: Boolean,
    val maxContext: Int,
)

sealed interface EngineState {
    data object Idle : EngineState
    data class Loading(val modelId: String) : EngineState
    data class Ready(val modelId: String) : EngineState
    data class Error(val error: InferenceError) : EngineState
}

interface InferenceEngine {
    val state: StateFlow<EngineState>
    fun capabilities(modelId: String): EngineCapabilities

    /** Loads the model. Throws [InferenceException] on failure. No-op for remote engines. */
    suspend fun load(modelId: String)
    suspend fun unload()

    /** Cancelling the collector cancels generation. */
    fun generate(request: GenerationRequest): Flow<GenerationEvent>
}
