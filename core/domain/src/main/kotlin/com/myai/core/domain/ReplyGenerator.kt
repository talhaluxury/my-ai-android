package com.myai.core.domain

import com.myai.core.common.Ids
import com.myai.core.common.titleFromPrompt
import com.myai.core.inference.GenerationEvent
import com.myai.core.inference.GenerationParams
import com.myai.core.inference.GenerationRequest
import com.myai.core.inference.InferenceError
import com.myai.core.inference.InferenceException
import com.myai.core.inference.userMessage
import com.myai.core.model.Attachment
import com.myai.core.model.Conversation
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.ModelSource
import com.myai.core.model.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface SendProgress {
    data class Started(val assistantMessageId: String) : SendProgress
    data object Finished : SendProgress
    data class Failed(val error: InferenceError) : SendProgress
}

/**
 * Streams a reply for the last user message of a conversation into the database.
 * Cancelling the collector marks the reply INTERRUPTED and stops the engine.
 */
class ReplyGenerator @Inject constructor(
    private val conversations: ConversationRepository,
    private val messages: MessageRepository,
    private val models: ModelRepository,
    private val memory: MemoryRepository,
    private val settings: SettingsRepository,
    private val router: EngineRouter,
    private val promptBuilder: PromptBuilder,
) {
    fun generate(conversationId: String): Flow<SendProgress> = flow {
        val conversation = conversations.get(conversationId)
        if (conversation == null) {
            emit(SendProgress.Failed(InferenceError.Unknown("Conversation not found.")))
            return@flow
        }
        val s = settings.settings.first()
        val model = (conversation.modelId ?: s.defaultModelId)?.let { models.get(it) }
        if (model == null) {
            emit(SendProgress.Failed(InferenceError.NoModel))
            return@flow
        }
        if (model.source == ModelSource.REMOTE && s.offlineOnly) {
            emit(
                SendProgress.Failed(
                    InferenceError.Unsupported(
                        "Offline-only mode is on. Turn it off in Settings to use your own server, " +
                            "or pick a local model.",
                    ),
                ),
            )
            return@flow
        }

        val engine = router.engineFor(model)
        val history = messages.getAll(conversationId)
        val facts = if (s.memoryEnabled) {
            try {
                memory.getEnabled()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList() // memory is optional: a read failure must never block a reply
            }
        } else {
            emptyList()
        }
        // The engine only learns whether a local model has a working projector when it loads the model, which
        // happens below. Until then the stored model record (a projector file was attached) is the best answer.
        val caps = engine.capabilities(model.id).let {
            if (model.source == ModelSource.LOCAL_GGUF) it.copy(supportsImages = model.supportsImages) else it
        }
        // Never answer a picture question with a model that cannot see: say so instead of ignoring the image.
        val newest = history.lastOrNull { it.role == Role.USER }
        if (newest != null && newest.attachments.isNotEmpty() && !caps.supportsImages) {
            val why = (imageSupportOf(model) as? ImageSupport.Unavailable)?.reason
                ?: "This model cannot look at images."
            emit(SendProgress.Failed(InferenceError.Unsupported(why)))
            return@flow
        }
        val plan = promptBuilder.plan(conversation, history, facts, s, caps)
        val turns = plan.turns
        if (plan.summaryChanged) {
            try {
                conversations.setSummary(conversationId, plan.summary, plan.summarizedUpTo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The digest is rebuilt on the next reply; failing to store it is not fatal.
            }
        }

        val assistant = Message(
            id = Ids.new(),
            conversationId = conversationId,
            role = Role.ASSISTANT,
            content = "",
            status = MessageStatus.STREAMING,
            modelId = model.id,
            lang = com.myai.core.model.Lang.UNKNOWN,
            attachments = emptyList(),
            createdAt = maxOf(System.currentTimeMillis(), (history.lastOrNull()?.createdAt ?: 0L) + 1),
            stats = null,
        )
        messages.insert(assistant)
        emit(SendProgress.Started(assistant.id))

        val buffer = StringBuilder()
        var lastFlush = System.currentTimeMillis()
        suspend fun flush() {
            if (buffer.isNotEmpty()) {
                messages.appendContent(assistant.id, buffer.toString())
                buffer.clear()
            }
            lastFlush = System.currentTimeMillis()
        }

        var finished = false
        try {
            engine.load(model.id)
            val request = GenerationRequest(
                modelId = model.id,
                turns = turns,
                params = GenerationParams(
                    temperature = s.temperature,
                    topP = s.topP,
                    maxNewTokens = s.maxNewTokens,
                    contextWindow = plan.windowTokens,
                ),
            )
            engine.generate(request).collect { event ->
                when (event) {
                    is GenerationEvent.Token -> {
                        buffer.append(event.text)
                        if (buffer.length >= FLUSH_CHARS || System.currentTimeMillis() - lastFlush > FLUSH_MS) flush()
                    }
                    is GenerationEvent.Done -> {
                        flush()
                        messages.updateStatus(assistant.id, MessageStatus.COMPLETE, event.stats, null)
                        finished = true
                        emit(SendProgress.Finished)
                    }
                    is GenerationEvent.Failed -> {
                        flush()
                        messages.updateStatus(assistant.id, MessageStatus.ERROR, null, event.error.userMessage())
                        finished = true
                        emit(SendProgress.Failed(event.error))
                    }
                }
            }
            if (!finished) {
                flush()
                messages.updateStatus(assistant.id, MessageStatus.COMPLETE, null, null)
                emit(SendProgress.Finished)
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                flush()
                messages.updateStatus(assistant.id, MessageStatus.INTERRUPTED, null, null)
            }
            throw e
        } catch (e: InferenceException) {
            withContext(NonCancellable) {
                flush()
                messages.updateStatus(assistant.id, MessageStatus.ERROR, null, e.error.userMessage())
            }
            emit(SendProgress.Failed(e.error))
        } catch (e: Exception) {
            val err = InferenceError.Unknown(e.message ?: "Unexpected error.")
            withContext(NonCancellable) {
                flush()
                messages.updateStatus(assistant.id, MessageStatus.ERROR, null, err.userMessage())
            }
            emit(SendProgress.Failed(err))
        }
    }

    private companion object {
        const val FLUSH_CHARS = 24
        const val FLUSH_MS = 300L
    }
}

class SendMessageUseCase @Inject constructor(
    private val conversations: ConversationRepository,
    private val messages: MessageRepository,
    private val generator: ReplyGenerator,
) {
    operator fun invoke(
        conversationId: String,
        text: String,
        attachments: List<Attachment> = emptyList(),
    ): Flow<SendProgress> = flow {
        val conversation: Conversation? = conversations.get(conversationId)
        val userMessage = Message(
            id = Ids.new(),
            conversationId = conversationId,
            role = Role.USER,
            content = text.trim(),
            status = MessageStatus.COMPLETE,
            modelId = null,
            lang = LanguageDetector.detect(text),
            attachments = attachments,
            createdAt = System.currentTimeMillis(),
            stats = null,
        )
        messages.insert(userMessage)
        if (conversation != null && conversation.title == Conversation.DEFAULT_TITLE) {
            conversations.rename(conversationId, titleFromPrompt(text))
        }
        generator.generate(conversationId).collect { emit(it) }
    }
}

class RegenerateUseCase @Inject constructor(
    private val messages: MessageRepository,
    private val generator: ReplyGenerator,
) {
    /** Deletes the assistant message [fromMessageId] (and anything after it) and generates again. */
    operator fun invoke(conversationId: String, fromMessageId: String): Flow<SendProgress> = flow {
        messages.deleteFrom(fromMessageId)
        generator.generate(conversationId).collect { emit(it) }
    }
}
