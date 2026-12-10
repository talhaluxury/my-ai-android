package com.myai.inference.online

import android.os.SystemClock
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.ProviderRepository
import com.myai.core.domain.SecretStore
import com.myai.core.domain.ServerUrlPolicy
import com.myai.core.inference.EngineCapabilities
import com.myai.core.inference.EngineState
import com.myai.core.inference.GenerationEvent
import com.myai.core.inference.GenerationRequest
import com.myai.core.inference.InferenceEngine
import com.myai.core.inference.InferenceError
import com.myai.core.inference.InferenceException
import com.myai.core.model.GenerationStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OPTIONAL online engine. It only talks to an OpenAI-compatible chat endpoint on a server
 * that the user runs and configures (for example llama.cpp's own server on their PC).
 * It is never used unless the user turns off Offline-only mode and selects such a model.
 */
@Singleton
class OnlineEngine @Inject constructor(
    private val models: ModelRepository,
    private val providers: ProviderRepository,
    private val secrets: SecretStore,
) : InferenceEngine {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        // A redirect could move the conversation to a host or scheme that ServerUrlPolicy never checked.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    override fun capabilities(modelId: String) =
        EngineCapabilities(supportsImages = false, supportsStreaming = true, maxContext = 32768)

    override suspend fun load(modelId: String) {
        val model = models.get(modelId) ?: throw InferenceException(InferenceError.NoModel)
        if (model.providerId == null || providers.get(model.providerId!!) == null) {
            throw InferenceException(InferenceError.Unsupported("The server for this model was removed."))
        }
        _state.value = EngineState.Ready(modelId)
    }

    override suspend fun unload() {
        _state.value = EngineState.Idle
    }

    override fun generate(request: GenerationRequest): Flow<GenerationEvent> = flow {
        val model = models.get(request.modelId)
        val provider = model?.providerId?.let { providers.get(it) }
        if (model == null || provider == null) {
            emit(GenerationEvent.Failed(InferenceError.NoModel))
            return@flow
        }
        ServerUrlPolicy.validate(provider.baseUrl)?.let {
            emit(GenerationEvent.Failed(InferenceError.Unsupported(it)))
            return@flow
        }
        val token = provider.secretAlias?.let { secrets.get(it) }

        val body = buildJsonObject {
            put("model", model.remoteModelName ?: "default")
            put("stream", true)
            put("temperature", request.params.temperature)
            put("top_p", request.params.topP)
            put("max_tokens", request.params.maxNewTokens)
            put(
                "messages",
                buildJsonArray {
                    request.turns.forEach { turn ->
                        add(
                            buildJsonObject {
                                put("role", turn.role.name.lowercase())
                                put("content", turn.text)
                            },
                        )
                    }
                },
            )
        }.toString()

        val req = try { Request.Builder()
            .url(endpoint(provider.baseUrl))
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("Accept", "text/event-stream")
            .apply { if (!token.isNullOrBlank()) header("Authorization", "Bearer $token") }
            .build()
        } catch (e: IllegalArgumentException) {
            // No exception text: it can contain the access token.
            emit(GenerationEvent.Failed(InferenceError.Unsupported("The server address or access token has invalid characters.")))
            return@flow
        }

        val call = client.newCall(req)
        val completion = currentCoroutineContext()[Job]?.invokeOnCompletion { if (it != null) call.cancel() }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    emit(GenerationEvent.Failed(mapHttp(resp.code, resp.header("Retry-After"))))
                    return@flow
                }
                val source = resp.body?.source()
                if (source == null) {
                    emit(GenerationEvent.Failed(InferenceError.Network("The server sent an empty response.")))
                    return@flow
                }
                var tokens = 0
                var firstAt = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val delta = parseDelta(data)
                    if (delta.isNotEmpty()) {
                        if (firstAt == 0L) firstAt = SystemClock.elapsedRealtime()
                        tokens++
                        emit(GenerationEvent.Token(delta))
                    }
                }
                val secs = if (firstAt == 0L) 0f else (SystemClock.elapsedRealtime() - firstAt) / 1000f
                emit(GenerationEvent.Done(GenerationStats(0, tokens, if (secs > 0f) tokens / secs else 0f)))
            }
        } catch (e: IOException) {
            if (currentCoroutineContext()[Job]?.isActive != false) {
                emit(GenerationEvent.Failed(InferenceError.Network(e.message ?: "connection failed")))
            }
        } finally {
            completion?.dispose()
        }
    }.flowOn(Dispatchers.IO)

    private fun endpoint(base: String): String {
        val b = base.trim().trimEnd('/')
        return if (b.endsWith("/v1")) "$b/chat/completions" else "$b/v1/chat/completions"
    }

    private fun mapHttp(code: Int, retryAfter: String?): InferenceError = when (code) {
        401, 403 -> InferenceError.Auth("HTTP $code")
        429 -> InferenceError.RateLimited(retryAfter?.toIntOrNull())
        else -> InferenceError.Network("The server answered with HTTP $code.")
    }

    private fun parseDelta(data: String): String = try {
        Json.parseToJsonElement(data).jsonObject["choices"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
    } catch (e: Exception) {
        ""
    }
}
