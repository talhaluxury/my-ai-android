package com.myai.feature.settings

import com.myai.core.domain.userMessage as saveMessage
import com.myai.core.domain.SaveMemoryResult
import com.myai.core.domain.UpdateMemoryUseCase
import com.myai.core.domain.SaveMemoryUseCase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myai.core.domain.ConversationRepository
import com.myai.core.domain.MemoryRepository
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.ProviderRepository
import com.myai.core.domain.SettingsRepository
import com.myai.core.domain.SpeechOptions
import com.myai.core.domain.TtsEvent
import com.myai.core.domain.VoiceOption
import com.myai.core.domain.VoiceOutput
import com.myai.core.model.Lang
import kotlinx.coroutines.Job
import com.myai.core.model.AppSettings
import com.myai.core.model.MemoryFact
import com.myai.core.model.Provider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val facts: List<MemoryFact> = emptyList(),
    val providers: List<Provider> = emptyList(),
    val message: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val memory: MemoryRepository,
    private val providers: ProviderRepository,
    private val models: ModelRepository,
    private val conversations: ConversationRepository,
    private val saveMemory: SaveMemoryUseCase,
    private val updateMemory: UpdateMemoryUseCase,
    private val voiceOutput: VoiceOutput,
) : ViewModel() {

    private val _voices = MutableStateFlow<List<VoiceOption>>(emptyList())

    /** Installed text-to-speech voices; filled by [loadVoices]. */
    val voices: StateFlow<List<VoiceOption>> = _voices
    private var sampleJob: Job? = null

    fun loadVoices() {
        viewModelScope.launch { _voices.value = try { voiceOutput.voices() } catch (e: Exception) { emptyList() } }
    }

    /** Speaks a short sample with the current voice settings so the user can hear them. */
    fun playSample() {
        sampleJob?.cancel()
        voiceOutput.stop()
        sampleJob = viewModelScope.launch {
            val s = state.value.settings
            val urdu = s.ttsLocale?.startsWith("ur") == true
            val text = if (urdu) "\u06C1\u06CC\u0644\u0648\u060C \u0645\u06CC\u06BA \u0645\u0627\u0626\u06CC \u0627\u06D2 \u0622\u0626\u06CC \u06C1\u0648\u06BA\u06D4"
                else "Hello, this is MY AI reading a sample sentence."
            voiceOutput.speak(text, if (urdu) Lang.UR else Lang.EN, SpeechOptions(s.ttsLocale, s.ttsVoice, s.ttsRate, s.ttsPitch))
                .collect { if (it is TtsEvent.Error) message.update { _ -> it.message } }
        }
    }

    override fun onCleared() {
        voiceOutput.stop()
    }

    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<SettingsUiState> = combine(
        repo.settings, memory.observeFacts(), providers.observeAll(), message,
    ) { s, f, p, m -> SettingsUiState(s, f, p, m) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { repo.update(transform) }
    fun dismissMessage() { message.value = null }

    fun addFact(text: String) = viewModelScope.launch {
        val r = try { saveMemory(text) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        message.update { r?.saveMessage() ?: "Could not save to memory." }
    }

    fun editFact(id: String, text: String) = viewModelScope.launch {
        val r = try { updateMemory(id, text) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        message.update { if (r == SaveMemoryResult.Saved) "Memory updated." else r?.saveMessage() ?: "Could not update memory." }
    }

    fun setFactEnabled(id: String, enabled: Boolean) = viewModelScope.launch { memory.setEnabled(id, enabled) }
    fun deleteFact(id: String) = viewModelScope.launch { memory.delete(id) }

    fun clearMemory() = viewModelScope.launch {
        memory.deleteAll()
        message.update { "Memory cleared." }
    }

    fun deleteAllChats() = viewModelScope.launch {
        conversations.deleteAll()
        message.update { "All chats deleted." }
    }

    fun addServer(name: String, url: String, modelName: String, token: String) {
        viewModelScope.launch {
            try {
                require(modelName.isNotBlank()) { "Please enter the model name your server expects." }
                val p = providers.add(name, url, token.ifBlank { null })
                models.registerRemote(p.id, modelName.trim())
                message.value = "Server added. Select its model in Models or inside a chat."
            } catch (e: IllegalArgumentException) {
                message.value = e.message
            } catch (e: Exception) {
                message.value = e.message ?: "Could not add the server."
            }
        }
    }

    fun deleteServer(id: String) = viewModelScope.launch { providers.delete(id) }
}
