package com.myai.core.data

import com.myai.core.common.Ids
import com.myai.core.database.ConversationDao
import com.myai.core.database.escapeLike
import com.myai.core.database.MessageDao
import com.myai.core.database.toEntity
import com.myai.core.database.toModel
import com.myai.core.domain.ConversationRepository
import com.myai.core.model.Conversation
import com.myai.core.model.MessageHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationRepositoryImpl @Inject constructor(
    private val conversations: ConversationDao,
    private val messages: MessageDao,
) : ConversationRepository {

    override fun observeAll(): Flow<List<Conversation>> =
        conversations.observeAll().map { list -> list.map { it.toModel() } }

    override fun observe(id: String): Flow<Conversation?> =
        conversations.observe(id).map { it?.toModel() }

    override fun search(query: String): Flow<List<Conversation>> =
        conversations.search(escapeLike(query.trim())).map { list -> list.map { it.toModel() } }

    override fun searchMessages(query: String, limit: Int): Flow<List<MessageHit>> {
        val raw = query.trim()
        if (raw.isEmpty()) return flowOf(emptyList())
        return conversations.searchMessages(escapeLike(raw), raw, limit.coerceIn(1, 100))
            .map { rows -> rows.map { it.toModel() } }
    }

    override suspend fun get(id: String): Conversation? = conversations.get(id)?.toModel()

    override suspend fun create(modelId: String?): Conversation {
        val now = System.currentTimeMillis()
        val c = Conversation(Ids.new(), Conversation.DEFAULT_TITLE, modelId, null, false, now, now)
        conversations.insert(c.toEntity())
        return c
    }

    override suspend fun rename(id: String, title: String) =
        conversations.rename(id, title.trim().ifEmpty { Conversation.DEFAULT_TITLE }, System.currentTimeMillis())

    override suspend fun setPinned(id: String, pinned: Boolean) = conversations.setPinned(id, pinned)

    override suspend fun setModel(id: String, modelId: String?) = conversations.setModel(id, modelId)

    override suspend fun delete(id: String) {
        val paths = messages.attachmentPaths(id)
        conversations.delete(id)
        withContext(Dispatchers.IO) { paths.forEach { runCatching { File(it).delete() } } }
    }

    override suspend fun clearMessages(id: String) {
        val paths = messages.attachmentPaths(id)
        messages.clear(id)
        conversations.setSummary(id, null, 0)
        conversations.touch(id, System.currentTimeMillis())
        withContext(Dispatchers.IO) { paths.forEach { runCatching { File(it).delete() } } }
    }

    override suspend fun setSummary(id: String, summary: String?, upTo: Long) =
        conversations.setSummary(id, summary, upTo)

    override suspend fun deleteAll() {
        val paths = messages.allAttachmentPaths()
        conversations.deleteAll()
        withContext(Dispatchers.IO) { paths.forEach { runCatching { File(it).delete() } } }
    }
}
