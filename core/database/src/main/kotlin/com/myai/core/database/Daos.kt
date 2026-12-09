package com.myai.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE archived = 0 ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query(
        "SELECT * FROM conversations WHERE archived = 0 AND (title LIKE '%' || :q || '%' " +
            "OR id IN (SELECT conversationId FROM messages WHERE content LIKE '%' || :q || '%')) " +
            "ORDER BY pinned DESC, updatedAt DESC",
    )
    fun search(q: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observe(id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query("UPDATE conversations SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE conversations SET modelId = :modelId WHERE id = :id")
    suspend fun setModel(id: String, modelId: String?)

    @Query("UPDATE conversations SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}

@Dao
abstract class MessageDao {
    @Transaction
    @Query("SELECT * FROM messages WHERE conversationId = :cid ORDER BY createdAt ASC")
    abstract fun observe(cid: String): Flow<List<MessageWithAttachments>>

    @Transaction
    @Query("SELECT * FROM messages WHERE conversationId = :cid ORDER BY createdAt ASC")
    abstract suspend fun getAll(cid: String): List<MessageWithAttachments>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAttachments(attachments: List<AttachmentEntity>)

    @Transaction
    open suspend fun insert(message: MessageEntity, attachments: List<AttachmentEntity>) {
        insertMessage(message)
        if (attachments.isNotEmpty()) insertAttachments(attachments)
    }

    @Query("UPDATE messages SET content = content || :delta WHERE id = :id")
    abstract suspend fun appendContent(id: String, delta: String)

    @Query(
        "UPDATE messages SET status = :status, promptTokens = :promptTokens, " +
            "completionTokens = :completionTokens, tokensPerSec = :tps, errorMessage = :error WHERE id = :id",
    )
    abstract suspend fun updateStatus(
        id: String,
        status: String,
        promptTokens: Int?,
        completionTokens: Int?,
        tps: Float?,
        error: String?,
    )

    @Query(
        "DELETE FROM messages WHERE conversationId = (SELECT conversationId FROM messages WHERE id = :id) " +
            "AND createdAt >= (SELECT createdAt FROM messages WHERE id = :id)",
    )
    abstract suspend fun deleteFrom(id: String)

    @Query(
        "SELECT a.localPath FROM attachments a JOIN messages m ON a.messageId = m.id " +
            "WHERE m.conversationId = :cid",
    )
    abstract suspend fun attachmentPaths(cid: String): List<String>

    @Query("SELECT localPath FROM attachments")
    abstract suspend fun allAttachmentPaths(): List<String>

    /** A reply still marked STREAMING when the app starts belongs to a process that died. */
    @Query("UPDATE messages SET status = 'INTERRUPTED' WHERE status = 'STREAMING'")
    abstract suspend fun markStaleStreamingInterrupted(): Int
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM models ORDER BY displayName")
    fun observeAll(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models WHERE id = :id")
    suspend fun get(id: String): ModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ModelEntity)

    @Query("DELETE FROM models WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM models WHERE providerId = :providerId")
    suspend fun deleteByProvider(providerId: String)
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY name")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers WHERE id = :id")
    suspend fun get(id: String): ProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProviderEntity)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface MemoryFactDao {
    @Query("SELECT * FROM memory_facts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts WHERE enabled = 1 ORDER BY createdAt ASC")
    suspend fun getEnabled(): List<MemoryFactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MemoryFactEntity)

    @Query("UPDATE memory_facts SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM memory_facts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memory_facts")
    suspend fun deleteAll()
}
