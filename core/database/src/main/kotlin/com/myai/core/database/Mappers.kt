package com.myai.core.database

import com.myai.core.model.Attachment
import com.myai.core.model.Conversation
import com.myai.core.model.GenerationStats
import com.myai.core.model.Lang
import com.myai.core.model.MemoryFact
import com.myai.core.model.Message
import com.myai.core.model.MessageHit
import com.myai.core.model.MessageStatus
import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource
import com.myai.core.model.Provider
import com.myai.core.model.Role

fun ConversationEntity.toModel() =
    Conversation(id, title, modelId, systemPrompt, pinned, createdAt, updatedAt, summary, summarizedUpTo)

fun Conversation.toEntity() =
    ConversationEntity(
        id, title, modelId, systemPrompt, pinned, createdAt, updatedAt,
        summary = summary, summarizedUpTo = summarizedUpTo,
    )

fun MessageHitRow.toModel() = MessageHit(conversationId, title, snippet)

fun AttachmentEntity.toModel() = Attachment(id, localPath, mimeType, width, height)

fun MessageWithAttachments.toModel(): Message {
    val m = message
    val stats = if (m.promptTokens != null && m.completionTokens != null && m.tokensPerSec != null) {
        GenerationStats(m.promptTokens, m.completionTokens, m.tokensPerSec)
    } else {
        null
    }
    return Message(
        id = m.id,
        conversationId = m.conversationId,
        role = runCatching { Role.valueOf(m.role) }.getOrDefault(Role.USER),
        content = m.content,
        status = runCatching { MessageStatus.valueOf(m.status) }.getOrDefault(MessageStatus.COMPLETE),
        modelId = m.modelId,
        lang = runCatching { Lang.valueOf(m.lang) }.getOrDefault(Lang.UNKNOWN),
        attachments = attachments.map { it.toModel() },
        createdAt = m.createdAt,
        stats = stats,
        errorMessage = m.errorMessage,
    )
}

fun Message.toEntity() = MessageEntity(
    id = id,
    conversationId = conversationId,
    role = role.name,
    content = content,
    status = status.name,
    modelId = modelId,
    lang = lang.name,
    promptTokens = stats?.promptTokens,
    completionTokens = stats?.completionTokens,
    tokensPerSec = stats?.tokensPerSec,
    errorMessage = errorMessage,
    createdAt = createdAt,
)

fun Message.attachmentEntities() = attachments.map {
    AttachmentEntity(it.id, id, "IMAGE", it.localPath, it.mimeType, it.width, it.height)
}

fun ModelEntity.toModel() = ModelInfo(
    id = id,
    displayName = displayName,
    source = runCatching { ModelSource.valueOf(source) }.getOrDefault(ModelSource.LOCAL_GGUF),
    contextLength = contextLength,
    supportsImages = supportsImages,
    languageNotes = languageNotes,
    sizeBytes = sizeBytes,
    license = license,
    filePath = filePath,
    mmprojPath = mmprojPath,
    providerId = providerId,
    remoteModelName = remoteModelName,
    quantization = quantization,
)

fun ModelInfo.toEntity() = ModelEntity(
    id = id,
    displayName = displayName,
    source = source.name,
    filePath = filePath,
    mmprojPath = mmprojPath,
    sizeBytes = sizeBytes,
    quantization = quantization,
    contextLength = contextLength,
    supportsImages = supportsImages,
    languageNotes = languageNotes,
    license = license,
    providerId = providerId,
    remoteModelName = remoteModelName,
    sha256 = null,
)

fun ProviderEntity.toModel() = Provider(id, name, baseUrl, secretAlias)
fun Provider.toEntity() =
    ProviderEntity(id, name, baseUrl, if (secretAlias == null) "NONE" else "BEARER", secretAlias)

fun MemoryFactEntity.toModel() = MemoryFact(id, content, enabled, createdAt, if (updatedAt > 0) updatedAt else createdAt)
