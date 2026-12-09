package com.myai.core.domain

import com.myai.core.model.AppSettings
import com.myai.core.model.Attachment
import com.myai.core.model.Conversation
import com.myai.core.model.GenerationStats
import com.myai.core.model.MemoryFact
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.ModelInfo
import com.myai.core.model.Provider
import kotlinx.coroutines.flow.Flow

interface ConversationRepository {
    fun observeAll(): Flow<List<Conversation>>
    fun observe(id: String): Flow<Conversation?>
    fun search(query: String): Flow<List<Conversation>>
    suspend fun get(id: String): Conversation?
    suspend fun create(modelId: String?): Conversation
    suspend fun rename(id: String, title: String)
    suspend fun setPinned(id: String, pinned: Boolean)
    suspend fun setModel(id: String, modelId: String?)

    /** Cascades messages and deletes attachment files. */
    suspend fun delete(id: String)
    suspend fun deleteAll()
}

interface MessageRepository {
    fun observe(conversationId: String): Flow<List<Message>>
    suspend fun getAll(conversationId: String): List<Message>
    suspend fun insert(message: Message)
    suspend fun appendContent(id: String, delta: String)
    suspend fun updateStatus(
        id: String,
        status: MessageStatus,
        stats: GenerationStats? = null,
        error: String? = null,
    )

    /** Deletes the message with [id] and every later message in its conversation (for regenerate). */
    suspend fun deleteFrom(id: String)

    /**
     * Marks replies left in STREAMING state (the process was killed mid-generation) as INTERRUPTED.
     * Call once at app start, before any generation can begin. Returns how many were fixed.
     */
    suspend fun recoverInterrupted(): Int
}

interface ModelRepository {
    fun observeInstalled(): Flow<List<ModelInfo>>
    suspend fun get(id: String): ModelInfo?

    /** Copies a .gguf chosen through the system file picker into app-private storage. */
    suspend fun registerLocal(uri: String, mmprojUri: String? = null): ModelInfo

    /** Registers a .gguf already inside app-private storage (used by the downloader). */
    suspend fun registerLocalFile(path: String, displayName: String? = null): ModelInfo
    suspend fun registerRemote(providerId: String, remoteName: String): ModelInfo
    suspend fun remove(modelId: String, deleteFiles: Boolean)
}

sealed interface DownloadState {
    data class Progress(val bytes: Long, val total: Long) : DownloadState
    data class Done(val path: String) : DownloadState
    data class Failed(val message: String) : DownloadState
}

interface ModelDownloader {
    /** Resumable. Cancelling the collector pauses the download; calling again resumes it. */
    fun download(url: String, sha256: String?): Flow<DownloadState>
}

interface MemoryRepository {
    fun observeFacts(): Flow<List<MemoryFact>>
    suspend fun getEnabled(): List<MemoryFact>
    suspend fun add(content: String)
    suspend fun setEnabled(id: String, enabled: Boolean)
    suspend fun delete(id: String)
    suspend fun deleteAll()
}

interface ProviderRepository {
    fun observeAll(): Flow<List<Provider>>
    suspend fun get(id: String): Provider?

    /** Throws [IllegalArgumentException] if the URL is not allowed by [ServerUrlPolicy]. */
    suspend fun add(name: String, baseUrl: String, token: String?): Provider
    suspend fun delete(id: String)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

/** Backed by the Android Keystore. Used only for an optional token of a user-run server. */
interface SecretStore {
    suspend fun put(alias: String, secret: String)
    suspend fun get(alias: String): String?
    suspend fun delete(alias: String)
}

interface EngineRouter {
    fun engineFor(model: ModelInfo): com.myai.core.inference.InferenceEngine
}

sealed interface SpeechEvent {
    data class Partial(val text: String) : SpeechEvent
    data class Final(val text: String) : SpeechEvent
    data class Error(val code: Int) : SpeechEvent
}

sealed interface TtsEvent {
    data object Started : TtsEvent
    data object Done : TtsEvent
    data class Error(val message: String) : TtsEvent
}

interface VoiceInput {
    val isAvailable: Boolean
    fun listen(locale: String?): Flow<SpeechEvent>
    fun stop()
}

interface VoiceOutput {
    fun speak(text: String, lang: com.myai.core.model.Lang): Flow<TtsEvent>
    fun stop()
}

interface ImagePreprocessor {
    suspend fun prepare(uri: String, maxSidePx: Int): Attachment
}
