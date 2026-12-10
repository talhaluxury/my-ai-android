package com.myai.feature.chat

import kotlinx.coroutines.cancelAndJoin
import com.myai.core.domain.userMessage as saveMessage
import com.myai.core.domain.SaveMemoryResult
import com.myai.core.domain.SaveMemoryUseCase
import com.myai.core.domain.ClearConversationUseCase
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myai.core.domain.ConversationRepository
import com.myai.core.domain.DEFAULT_IMAGE_QUESTION
import com.myai.core.domain.ImagePreprocessor
import com.myai.core.domain.ImageSupport
import com.myai.core.domain.ReplyGenerator
import com.myai.core.domain.SpeechErrors
import com.myai.core.domain.SpeechOptions
import com.myai.core.domain.TtsEvent
import com.myai.core.domain.imageSupportOf
import com.myai.core.domain.LanguageDetector
import com.myai.core.domain.MessageRepository
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.RegenerateUseCase
import com.myai.core.domain.SendMessageUseCase
import com.myai.core.domain.SendProgress
import com.myai.core.domain.SettingsRepository
import com.myai.core.domain.SpeechEvent
import com.myai.core.domain.VoiceInput
import com.myai.core.domain.VoiceOutput
import com.myai.core.inference.userMessage
import com.myai.core.model.Attachment
import com.myai.core.model.Conversation
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.ModelInfo
import com.myai.core.model.Role
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where the voice-input flow is. Drives the status bar above the message box. */
enum class VoiceStage { IDLE, STARTING, LISTENING, PROCESSING }

/** What the "action" button of the error banner does. */
enum class ErrorAction { OPEN_APP_SETTINGS, OPEN_MODELS, RETRY }

data class ChatUiState(
    val conversation: Conversation? = null,
    val messages: List<Message> = emptyList(),
    val models: List<ModelInfo> = emptyList(),
    val activeModel: ModelInfo? = null,
    val isGenerating: Boolean = false,
    val input: String = "",
    val listening: Boolean = false,
    val speakingMessageId: String? = null,
    val error: String? = null,
    val pendingAttachments: List<Attachment> = emptyList(),
    val micAvailable: Boolean = false,
    val memoryEnabled: Boolean = true,
    val notice: String? = null,
    val voiceStage: VoiceStage = VoiceStage.IDLE,
    val speechPaused: Boolean = false,
    val speechCanPause: Boolean = false,
    val errorAction: ErrorAction? = null,
    /** Null = this chat's model can be asked about pictures. */
    val imageUnavailableReason: String? = null,
)

private data class Local(
    val input: String = "",
    val generating: Boolean = false,
    val listening: Boolean = false,
    val speakingId: String? = null,
    val error: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val notice: String? = null,
    val voiceStage: VoiceStage = VoiceStage.IDLE,
    val speechPaused: Boolean = false,
    val errorAction: ErrorAction? = null,
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val conversations: ConversationRepository,
    private val messageRepo: MessageRepository,
    modelRepo: ModelRepository,
    private val settingsRepo: SettingsRepository,
    private val sendMessage: SendMessageUseCase,
    private val regenerate: RegenerateUseCase,
    private val replyGenerator: ReplyGenerator,
    private val voiceInput: VoiceInput,
    private val voiceOutput: VoiceOutput,
    private val images: ImagePreprocessor,
    private val saveMemory: SaveMemoryUseCase,
    private val clearConversation: ClearConversationUseCase,
) : ViewModel() {

    private val conversationId: String = checkNotNull(savedState["id"])
    private val local = MutableStateFlow(Local())
    private var generationJob: Job? = null
    private var listenJob: Job? = null
    private var speakJob: Job? = null

    val state: StateFlow<ChatUiState> = combine(
        conversations.observe(conversationId),
        messageRepo.observe(conversationId),
        modelRepo.observeInstalled(),
        settingsRepo.settings,
        local,
    ) { conv, msgs, models, settings, l ->
        val active = models.firstOrNull { it.id == (conv?.modelId ?: settings.defaultModelId) }
        ChatUiState(
            conversation = conv,
            messages = msgs,
            models = models,
            activeModel = active,
            isGenerating = l.generating,
            input = l.input,
            listening = l.voiceStage != VoiceStage.IDLE,
            speakingMessageId = l.speakingId,
            error = l.error,
            pendingAttachments = l.attachments,
            micAvailable = voiceInput.isAvailable,
            memoryEnabled = settings.memoryEnabled,
            notice = l.notice,
            voiceStage = l.voiceStage,
            speechPaused = l.speechPaused,
            speechCanPause = voiceOutput.canPause,
            errorAction = l.errorAction,
            imageUnavailableReason = (imageSupportOf(active) as? ImageSupport.Unavailable)?.reason,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    fun onInputChange(text: String) = local.update { it.copy(input = text) }
    fun dismissError() = local.update { it.copy(error = null, errorAction = null) }
    private fun fail(message: String, action: ErrorAction? = null) =
        local.update { it.copy(error = message, errorAction = action) }
    fun dismissNotice() = local.update { it.copy(notice = null) }

    /** Explicit user action only: nothing from a chat is ever saved to memory automatically. */
    fun saveToMemory(message: Message) {
        if (message.role != Role.USER) return
        viewModelScope.launch {
            val result = try {
                saveMemory(message.content)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val text = result?.saveMessage() ?: "Could not save to memory."
            local.update { if (result is SaveMemoryResult.Saved) it.copy(notice = text) else it.copy(error = text) }
        }
    }

    /** Stops any running reply, then deletes all messages of this chat (the chat itself stays). */
    fun clearChat() {
        viewModelScope.launch {
            generationJob?.cancelAndJoin()
            try {
                clearConversation(conversationId)
                local.update { it.copy(notice = "Conversation cleared.", error = null) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(error = "Could not clear the conversation.") }
            }
        }
    }

    fun send() {
        val attachments = local.value.attachments
        // A picture without a question is sent with a default one, so the user can just attach and send.
        val text = local.value.input.trim().ifEmpty { if (attachments.isNotEmpty()) DEFAULT_IMAGE_QUESTION else "" }
        if (text.isEmpty() || local.value.generating) return
        if (attachments.isNotEmpty()) {
            val unavailable = state.value.imageUnavailableReason
            if (unavailable != null) {
                // Keep the text and pictures in the box: nothing is sent, nothing is "analysed" by a model that cannot see.
                fail(unavailable, ErrorAction.OPEN_MODELS)
                return
            }
        }
        local.update { it.copy(input = "", attachments = emptyList(), error = null, errorAction = null) }
        run(sendMessage(conversationId, text, attachments), autoSpeak = true)
    }

    fun regenerateLast() {
        if (local.value.generating) return
        val msgs = state.value.messages
        // A reply that never started (for example the picture could not be read) leaves the user message last:
        // regenerate then simply asks for the missing reply.
        if (msgs.lastOrNull()?.role == Role.USER) {
            local.update { it.copy(error = null, errorAction = null) }
            run(replyGenerator.generate(conversationId), autoSpeak = true)
            return
        }
        val last = msgs.lastOrNull { it.role == Role.ASSISTANT } ?: return
        run(regenerate(conversationId, last.id), autoSpeak = true)
    }

    private fun run(flow: kotlinx.coroutines.flow.Flow<SendProgress>, autoSpeak: Boolean = false) {
        local.update { it.copy(generating = true) }
        generationJob = viewModelScope.launch {
            var replyId: String? = null
            var completed = false
            try {
                flow.collect { p ->
                    when (p) {
                        is SendProgress.Started -> replyId = p.assistantMessageId
                        is SendProgress.Finished -> completed = true
                        is SendProgress.Failed -> {
                            val retry = state.value.messages.lastOrNull()?.role == Role.USER
                            fail(p.error.userMessage(), if (retry) ErrorAction.RETRY else null)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // For example a full disk while saving the message: show it instead of crashing.
                fail("Could not complete the reply. Check free storage and try again.")
            } finally {
                local.update { it.copy(generating = false) }
            }
            // Read the finished reply aloud when the user turned that on in Settings.
            val id = replyId
            if (autoSpeak && completed && id != null && settingsRepo.settings.first().ttsEnabled) {
                messageRepo.getAll(conversationId).firstOrNull { it.id == id }?.let { speak(it) }
            }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
    }

    fun setModel(modelId: String) {
        viewModelScope.launch { conversations.setModel(conversationId, modelId) }
    }

    fun startListening() {
        if (local.value.voiceStage != VoiceStage.IDLE) return
        // The recogniser must not hear the phone's own voice.
        stopSpeaking()
        val base = local.value.input.trim()
        fun withBase(spoken: String) = if (base.isEmpty()) spoken else "$base $spoken"
        local.update { it.copy(voiceStage = VoiceStage.STARTING, error = null, errorAction = null, notice = null) }
        listenJob = viewModelScope.launch {
            try {
                val s = settingsRepo.settings.first()
                voiceInput.listen(s.sttLocale, s.sttOnDeviceOnly).collect { ev ->
                    when (ev) {
                        SpeechEvent.Ready -> local.update { it.copy(voiceStage = VoiceStage.LISTENING) }
                        SpeechEvent.Processing -> local.update { it.copy(voiceStage = VoiceStage.PROCESSING) }
                        is SpeechEvent.Partial -> local.update { it.copy(input = withBase(ev.text)) }
                        is SpeechEvent.Final -> {
                            local.update { it.copy(input = withBase(ev.text)) }
                            val canSend = s.voiceAutoSend && !local.value.generating
                            if (canSend) {
                                local.update { it.copy(voiceStage = VoiceStage.IDLE) }
                                send()
                            }
                        }
                        is SpeechEvent.Error -> when {
                            SpeechErrors.isNoSpeech(ev.code) ->
                                local.update { it.copy(notice = SpeechErrors.describe(ev.code), input = base) }
                            SpeechErrors.isPermission(ev.code) -> fail(SpeechErrors.describe(ev.code), ErrorAction.OPEN_APP_SETTINGS)
                            else -> fail(SpeechErrors.describe(ev.code))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Voice input failed. Try again.")
            } finally {
                local.update { it.copy(voiceStage = VoiceStage.IDLE) }
            }
        }
    }

    /** Stops recording and uses what was heard so far. */
    fun stopListening() {
        voiceInput.stop()
    }

    /** Stops recording and throws the audio away. */
    fun cancelListening() {
        voiceInput.cancel()
        listenJob?.cancel()
    }

    /** The microphone permission was refused. [permanent] = Android will not ask again, so only Settings can fix it. */
    fun onMicPermissionDenied(permanent: Boolean) {
        if (permanent) {
            fail("Microphone permission is turned off for MY AI. Turn it on in the app settings to use voice input.", ErrorAction.OPEN_APP_SETTINGS)
        } else {
            fail("Voice input needs the microphone. Tap the microphone again and allow it.")
        }
    }

    fun onMicUnavailable() = fail(SpeechErrors.describe(SpeechErrors.NO_RECOGNIZER))

    fun toggleSpeak(message: Message) {
        if (local.value.speakingId == message.id) stopSpeaking() else speak(message)
    }

    private fun speak(message: Message) {
        stopSpeaking()
        local.update { it.copy(speakingId = message.id, speechPaused = false) }
        speakJob = viewModelScope.launch {
            try {
                val s = settingsRepo.settings.first()
                val options = SpeechOptions(s.ttsLocale, s.ttsVoice, s.ttsRate, s.ttsPitch)
                voiceOutput.speak(message.content, LanguageDetector.detect(message.content), options).collect { ev ->
                    when (ev) {
                        is TtsEvent.Error -> fail(ev.message)
                        TtsEvent.Paused -> local.update { it.copy(speechPaused = true) }
                        TtsEvent.Resumed -> local.update { it.copy(speechPaused = false) }
                        TtsEvent.Started, TtsEvent.Done -> Unit
                    }
                }
            } finally {
                local.update { if (it.speakingId == message.id) it.copy(speakingId = null, speechPaused = false) else it }
            }
        }
    }

    fun stopSpeaking() {
        speakJob?.cancel()
        voiceOutput.stop()
        local.update { it.copy(speakingId = null, speechPaused = false) }
    }

    fun pauseSpeaking() {
        voiceOutput.pause()
    }

    fun resumeSpeaking() {
        voiceOutput.resume()
    }

    /** The paperclip was tapped. Opens the picker only if the chat's model can read pictures, otherwise explains why not. */
    fun requestImagePicker(open: () -> Unit) {
        val reason = state.value.imageUnavailableReason
        if (reason == null) open() else fail(reason, ErrorAction.OPEN_MODELS)
    }

    fun attachImage(uri: String) {
        if (local.value.attachments.size >= MAX_IMAGES) {
            fail("You can attach up to $MAX_IMAGES pictures to one message.")
            return
        }
        viewModelScope.launch {
            try {
                val a = images.prepare(uri, MAX_IMAGE_SIDE_PX)
                local.update { it.copy(attachments = it.attachments + a) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e.message ?: "Could not use that image.")
            }
        }
    }

    fun removeAttachment(id: String) {
        val gone = local.value.attachments.firstOrNull { it.id == id } ?: return
        local.update { s -> s.copy(attachments = s.attachments.filterNot { it.id == id }) }
        viewModelScope.launch { runCatching { images.discard(gone) } }  // never sent: delete the stored copy
    }

    override fun onCleared() {
        voiceOutput.stop()
        voiceInput.cancel()
    }

    private companion object {
        const val MAX_IMAGES = com.myai.core.domain.PromptBuilder.MAX_IMAGES_PER_MESSAGE

        /** Long side of a picture sent to the model. Bigger pictures cost far more time and memory on a phone. */
        const val MAX_IMAGE_SIDE_PX = 768
    }
}

val Message.isStreaming: Boolean get() = status == MessageStatus.STREAMING
