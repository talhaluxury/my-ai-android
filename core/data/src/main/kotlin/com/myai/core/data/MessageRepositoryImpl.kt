package com.myai.core.data

import com.myai.core.database.ConversationDao
import com.myai.core.database.MessageDao
import com.myai.core.database.attachmentEntities
import com.myai.core.database.toEntity
import com.myai.core.database.toModel
import com.myai.core.domain.MessageRepository
import com.myai.core.model.GenerationStats
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val messages: MessageDao,
    private val conversations: ConversationDao,
) : MessageRepository {

    override fun observe(conversationId: String): Flow<List<Message>> =
        messages.observe(conversationId).map { list -> list.map { it.toModel() } }

    override suspend fun getAll(conversationId: String): List<Message> =
        messages.getAll(conversationId).map { it.toModel() }

    override suspend fun insert(message: Message) {
        messages.insert(message.toEntity(), message.attachmentEntities())
        conversations.touch(message.conversationId, System.currentTimeMillis())
    }

    override suspend fun appendContent(id: String, delta: String) = messages.appendContent(id, delta)

    override suspend fun updateStatus(id: String, status: MessageStatus, stats: GenerationStats?, error: String?) =
        messages.updateStatus(
            id = id,
            status = status.name,
            promptTokens = stats?.promptTokens,
            completionTokens = stats?.completionTokens,
            tps = stats?.tokensPerSec,
            error = error,
        )

    override suspend fun deleteFrom(id: String) = messages.deleteFrom(id)

    override suspend fun recoverInterrupted(): Int = messages.markStaleStreamingInterrupted()
}
