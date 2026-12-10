package com.myai.core.domain

import com.myai.core.model.AppSettings
import com.myai.core.model.Attachment
import com.myai.core.model.Conversation
import com.myai.core.model.GenerationStats
import com.myai.core.model.MemoryFact
import com.myai.core.model.Message
import com.myai.core.model.MessageHit
import com.myai.core.model.MessageStatus
import com.myai.core.model.ModelInfo
import com.myai.core.model.Provider
import kotlinx.coroutines.flow.Flow

interface ConversationRepository {
    fun observeAll(): Flow<List<Conversation>>
    fun observe(id: String): Flow<Conversation?>
    fun search(query: String): Flow<List<Conversation>>

    /** Newest messages matching [query] (literal, case-insensitive for ASCII) with a short excerpt each. */
    fun searchMessages(query: String, limit: Int = 30): Flow<List<MessageHit>>
    suspend fun get(id: String): Conversation?
    suspend fun create(modelId: String?): Conversation
    suspend fun rename(id: String, title: String)
    suspend fun setPinned(id: String, pinned: Boolean)
    suspend fun setModel(id: String, modelId: String?)

    /** Cascades messages and deletes attachment files. */
    suspend fun delete(id: String)
    suspend fun deleteAll()

    /** Deletes every message (and attachment file) of one conversation and resets its summary; keeps the chat. */
    suspend fun clearMessages(id: String)

    /** Stores the digest of old messages. [upTo] is the `createdAt` of the newest message it covers. */
    suspend fun setSummary(id: String, summary: String?, upTo: Long)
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

    /**
     * Adds (or replaces) the vision projector of an installed local model: copies the chosen mmproj .gguf into
     * app-private storage and marks the model as image-capable. Whether the projector really matches the model is
     * only known when the engine loads it; a mismatch is then reported on the first image question.
     */
    suspend fun attachMmproj(modelId: String, mmprojUri: String): ModelInfo

    /** Removes the vision projector (and its file) again; the model keeps working for text. */
    suspend fun removeMmproj(modelId: String): ModelInfo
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

    /** Replaces the text of one fact. No-op for an unknown id or blank text. */
    suspend fun update(id: String, content: String)
    suspend fun count(): Int

    /** True if another fact (not [exceptId]) already has this text, ignoring case. */
    suspend fun hasSame(content: String, exceptId: String = ""): Boolean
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
    /** The microphone is open and the recognizer is waiting for speech. */
    data object Ready : SpeechEvent

    /** End of speech was detected; the recognizer is now working out the text. */
    data object Processing : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Final(val text: String) : SpeechEvent

    /** [code] is an `android.speech.SpeechRecognizer.ERROR_*` value or one of [SpeechErrors]'s negative codes. */
    data class Error(val code: Int) : SpeechEvent
}

sealed interface TtsEvent {
    data object Started : TtsEvent
    data object Done : TtsEvent
    data object Paused : TtsEvent
    data object Resumed : TtsEvent
    data class Error(val message: String) : TtsEvent
}

interface VoiceInput {
    val isAvailable: Boolean

    /**
     * Listens once. The flow ends after [SpeechEvent.Final] or [SpeechEvent.Error]; cancelling the collector
     * discards the recording. With [onDeviceOnly] the audio must stay on the phone: if no on-device recognizer
     * can be used, [SpeechEvent.Error] with [SpeechErrors.ON_DEVICE_UNAVAILABLE] is emitted instead of silently
     * using a network recognizer. (Android only lets an app force this on API 33+; see docs/VOICE_VISION.md.)
     */
    fun listen(locale: String?, onDeviceOnly: Boolean = false): Flow<SpeechEvent>

    /** Stops recording and delivers what was heard so far as [SpeechEvent.Final]. */
    fun stop()

    /** Stops recording and throws the audio away. */
    fun cancel() = stop()
}

/** How to speak. Null/default values mean "the engine's default". */
data class SpeechOptions(
    val localeTag: String? = null,
    val voiceId: String? = null,
    val rate: Float = 1.0f,
    val pitch: Float = 1.0f,
)

data class VoiceOption(
    val id: String,
    val displayName: String,
    val localeTag: String,
    val requiresNetwork: Boolean,
)

interface VoiceOutput {
    /** Speaks [text] (markdown is reduced to plain text first). The flow ends with Done or Error. */
    fun speak(text: String, lang: com.myai.core.model.Lang, options: SpeechOptions = SpeechOptions()): Flow<TtsEvent>

    /** Stops speaking and ends the flow of the current [speak] call. */
    fun stop()

    /** True when [pause] and [resume] work with this engine. */
    val canPause: Boolean get() = false

    /** Android's TextToSpeech cannot pause, so this stops at once and [resume] repeats the sentence that was cut off. */
    fun pause(): Boolean = false
    fun resume(): Boolean = false

    /** Installed voices of the platform engine (empty when unknown). */
    suspend fun voices(): List<VoiceOption> = emptyList()
}

interface ImagePreprocessor {
    /**
     * Decodes the picked image, applies its EXIF rotation, downsizes it to at most [maxSidePx] on the long side
     * and stores a JPEG copy in app-private storage. Throws [IllegalArgumentException] with a user-readable
     * message when the file is not a readable image.
     */
    suspend fun prepare(uri: String, maxSidePx: Int): Attachment

    /** Deletes the stored copy of an attachment that was never sent. */
    suspend fun discard(attachment: Attachment) {}
}
