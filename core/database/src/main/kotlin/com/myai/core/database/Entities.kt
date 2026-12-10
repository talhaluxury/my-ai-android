package com.myai.core.database

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "conversations", indices = [Index(value = ["pinned", "updatedAt"])])
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val modelId: String?,
    val systemPrompt: String?,
    val pinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val archived: Boolean = false,
    /** Added in DB v2. */
    val summary: String? = null,
    /** Added in DB v2. */
    @ColumnInfo(defaultValue = "0") val summarizedUpTo: Long = 0,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["conversationId", "createdAt"])],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val status: String,
    val modelId: String?,
    val lang: String,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val tokensPerSec: Float?,
    val errorMessage: String?,
    val createdAt: Long,
)

@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("messageId")],
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val type: String,
    val localPath: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
)

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val source: String,
    val filePath: String?,
    val mmprojPath: String?,
    val sizeBytes: Long?,
    val quantization: String?,
    val contextLength: Int,
    val supportsImages: Boolean,
    val languageNotes: String?,
    val license: String?,
    val providerId: String?,
    val remoteModelName: String?,
    val sha256: String?,
)

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val authType: String,
    val secretAlias: String?,
)

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey val id: String,
    val content: String,
    val sourceMessageId: String?,
    val enabled: Boolean,
    val createdAt: Long,
    /** Added in DB v2. */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

/** Row returned by the message search query; the excerpt is cut in SQL so whole messages are never loaded. */
data class MessageHitRow(
    val conversationId: String,
    val title: String,
    val snippet: String,
)

data class MessageWithAttachments(
    @Embedded val message: MessageEntity,
    @Relation(parentColumn = "id", entityColumn = "messageId")
    val attachments: List<AttachmentEntity>,
)
