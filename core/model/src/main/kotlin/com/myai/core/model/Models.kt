package com.myai.core.model

enum class Role { USER, ASSISTANT, SYSTEM }
enum class MessageStatus { COMPLETE, STREAMING, ERROR, INTERRUPTED }
enum class Lang { UR, EN, ROMAN_UR, UNKNOWN }
enum class ModelSource { LOCAL_GGUF, REMOTE }
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class GenerationStats(
    val promptTokens: Int,
    val completionTokens: Int,
    val tokensPerSec: Float,
)

data class Attachment(
    val id: String,
    val localPath: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
)

data class Conversation(
    val id: String,
    val title: String,
    val modelId: String?,
    val systemPrompt: String?,
    val pinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    /** Condensed digest of the oldest messages that no longer fit the context window (null = none yet). */
    val summary: String? = null,
    /** `createdAt` of the newest message already covered by [summary]; 0 when there is no summary. */
    val summarizedUpTo: Long = 0,
) {
    companion object {
        const val DEFAULT_TITLE = "New chat"
    }
}

data class Message(
    val id: String,
    val conversationId: String,
    val role: Role,
    val content: String,
    val status: MessageStatus,
    val modelId: String?,
    val lang: Lang,
    val attachments: List<Attachment>,
    val createdAt: Long,
    val stats: GenerationStats?,
    val errorMessage: String? = null,
)

data class ModelInfo(
    val id: String,
    val displayName: String,
    val source: ModelSource,
    val contextLength: Int,
    val supportsImages: Boolean,
    val languageNotes: String?,
    val sizeBytes: Long?,
    val license: String?,
    val filePath: String? = null,
    val mmprojPath: String? = null,
    val providerId: String? = null,
    val remoteModelName: String? = null,
    val quantization: String? = null,
)

/** A user-run, OpenAI-compatible server (optional online mode). Never a third-party AI company. */
data class Provider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val secretAlias: String?,
)

data class MemoryFact(
    val id: String,
    val content: String,
    val enabled: Boolean,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
)

/** A message that matched a chat search, with a short excerpt around the match. */
data class MessageHit(
    val conversationId: String,
    val conversationTitle: String,
    val snippet: String,
)

const val DEFAULT_SYSTEM_PROMPT =
    "You are MY AI, a helpful assistant running privately on the user's device. " +
        "Answer clearly and honestly. If you are not sure, say so. " +
        "Reply in the same language the user writes in (Urdu, English or Roman Urdu)."

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultModelId: String? = null,
    val offlineOnly: Boolean = true,
    val memoryEnabled: Boolean = true,
    val ttsEnabled: Boolean = false,
    val sttLocale: String? = null,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val maxNewTokens: Int = 512,
    val contextWindow: Int = 2048,
    val threads: Int = 4,
    val historyMessageLimit: Int = 20,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    /** Voice input: require the on-device recognizer (Android 13+); never fall back to a network recognizer. */
    val sttOnDeviceOnly: Boolean = true,
    /** Voice input: send the recognised text straight away instead of leaving it in the box for review. */
    val voiceAutoSend: Boolean = true,
    /** Voice output language tag (e.g. "en-US", "ur-PK"); null = follow the language of each reply. */
    val ttsLocale: String? = null,
    /** Voice output: name of a specific installed voice; null = the engine's default for the language. */
    val ttsVoice: String? = null,
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
)
