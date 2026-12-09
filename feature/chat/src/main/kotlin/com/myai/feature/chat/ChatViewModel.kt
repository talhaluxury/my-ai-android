package com.myai.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myai.core.domain.ConversationRepository
import com.myai.core.domain.ImagePreprocessor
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
)

private data class Local(
    val input: String = "",
    val generating: Boolean = false,
    val listening: Boolean = false,
    val speakingId: String? = null,
    val error: String? = null,
    val attachments: List<Attachment> = emptyList(),
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val conversations: ConversationRepository,
    messageRepo: MessageRepository,
    modelRepo: ModelRepository,
    private val settingsRepo: SettingsRepository,
    private val sendMessage: SendMessageUseCase,
    private val regenerate: RegenerateUseCase,
    private val voiceInput: VoiceInput,
    private val voiceOutput: VoiceOutput,
    private val images: ImagePreprocessor,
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
            listening = l.listening,
            speakingMessageId = l.speakingId,
            error = l.error,
            pendingAttachments = l.attachments,
            micAvailable = voiceInput.isAvailable,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    fun onInputChange(text: String) = local.update { it.copy(input = text) }
    fun dismissError() = local.update { it.copy(error = null) }

    fun send() {
        val text = local.value.input.trim()
        if (text.isEmpty() || local.value.generating) return
        val attachments = local.value.attachments
        local.update { it.copy(input = "", attachments = emptyList(), error = null) }
        run(sendMessage(conversationId, text, attachments))
    }

    fun regenerateLast() {
        if (local.value.generating) return
        val last = state.value.messages.lastOrNull { it.role == Role.ASSISTANT } ?: return
        run(regenerate(conversationId, last.id))
    }

    private fun run(flow: kotlinx.coroutines.flow.Flow<SendProgress>) {
        local.update { it.copy(generating = true) }
        generationJob = viewModelScope.launch {
            try {
                flow.collect { p ->
                    if (p is SendProgress.Failed) local.update { it.copy(error = p.error.userMessage()) }
                }
            } finally {
                local.update { it.copy(generating = false) }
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
        if (local.value.listening) return
        local.update { it.copy(listening = true, error = null) }
        listenJob = viewModelScope.launch {
            try {
                val locale = settingsRepo.settings.first().sttLocale
                voiceInput.listen(locale).collect { ev ->
                    when (ev) {
                        is SpeechEvent.Partial -> local.update { it.copy(input = ev.text) }
                        is SpeechEvent.Final -> local.update { it.copy(input = ev.text) }
                        is SpeechEvent.Error -> local.update {
                            it.copy(error = "Speech recognition failed (code ${ev.code}). Check the microphone and language packs.")
                        }
                    }
                }
            } finally {
                local.update { it.copy(listening = false) }
            }
        }
    }

    fun stopListening() {
        voiceInput.stop()
    }

    fun toggleSpeak(message: Message) {
        if (local.value.speakingId == message.id) {
            speakJob?.cancel()
            voiceOutput.stop()
            local.update { it.copy(speakingId = null) }
            return
        }
        speakJob?.cancel()
        local.update { it.copy(speakingId = message.id) }
        speakJob = viewModelScope.launch {
            try {
                voiceOutput.speak(message.content, LanguageDetector.detect(message.content)).collect { ev ->
                    if (ev is com.myai.core.domain.TtsEvent.Error) local.update { it.copy(error = ev.message) }
                }
            } finally {
                local.update { it.copy(speakingId = null) }
            }
        }
    }

    fun attachImage(uri: String) {
        viewModelScope.launch {
            try {
                val a = images.prepare(uri, 1024)
                local.update { it.copy(attachments = it.attachments + a) }
            } catch (e: Exception) {
                local.update { it.copy(error = e.message ?: "Could not use that image.") }
            }
        }
    }

    fun removeAttachment(id: String) = local.update { s -> s.copy(attachments = s.attachments.filterNot { it.id == id }) }

    override fun onCleared() {
        voiceOutput.stop()
        voiceInput.stop()
    }
}

val Message.isStreaming: Boolean get() = status == MessageStatus.STREAMING
