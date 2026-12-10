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

    /** [q] must already be LIKE-escaped with `\` (see [escapeLike]). */
    @Query(
        "SELECT * FROM conversations WHERE archived = 0 AND (title LIKE '%' || :q || '%' ESCAPE '\\' " +
            "OR id IN (SELECT conversationId FROM messages WHERE content LIKE '%' || :q || '%' ESCAPE '\\')) " +
            "ORDER BY pinned DESC, updatedAt DESC",
    )
    fun search(q: String): Flow<List<ConversationEntity>>

    /**
     * Newest matching messages with a ~200 character excerpt cut inside SQLite, so a huge message is never
     * copied into memory. [q] is LIKE-escaped, [raw] is the same text unescaped (for locating the excerpt).
     */
    @Query(
        "SELECT m.conversationId AS conversationId, c.title AS title, " +
            "substr(m.content, max(1, instr(lower(m.content), lower(:raw)) - 40), 200) AS snippet " +
            "FROM messages m JOIN conversations c ON c.id = m.conversationId " +
            "WHERE c.archived = 0 AND m.content LIKE '%' || :q || '%' ESCAPE '\\' " +
            "ORDER BY m.createdAt DESC LIMIT :limit",
    )
    fun searchMessages(q: String, raw: String, limit: Int): Flow<List<MessageHitRow>>

    @Query("UPDATE conversations SET summary = :summary, summarizedUpTo = :upTo WHERE id = :id")
    suspend fun setSummary(id: String, summary: String?, upTo: Long)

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

    /** Removes every message (attachments cascade) of one conversation; the conversation itself stays. */
    @Query("DELETE FROM messages WHERE conversationId = :cid")
    abstract suspend fun clear(cid: String)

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

    @Query("UPDATE memory_facts SET content = :content, updatedAt = :now WHERE id = :id")
    suspend fun updateContent(id: String, content: String, now: Long)

    @Query("SELECT COUNT(*) FROM memory_facts")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM memory_facts WHERE lower(content) = lower(:content) AND id != :exceptId")
    suspend fun countSame(content: String, exceptId: String): Int

    @Query("DELETE FROM memory_facts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memory_facts")
    suspend fun deleteAll()
}

/** Escapes `\`, `%` and `_` so user text is matched literally by `LIKE ... ESCAPE '\'`. */
fun escapeLike(text: String): String =
    text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
