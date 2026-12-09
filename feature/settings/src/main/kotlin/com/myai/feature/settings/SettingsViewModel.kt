package com.myai.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myai.core.domain.ConversationRepository
import com.myai.core.domain.MemoryRepository
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.ProviderRepository
import com.myai.core.domain.SettingsRepository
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
) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<SettingsUiState> = combine(
        repo.settings, memory.observeFacts(), providers.observeAll(), message,
    ) { s, f, p, m -> SettingsUiState(s, f, p, m) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { repo.update(transform) }
    fun dismissMessage() { message.value = null }

    fun addFact(text: String) = viewModelScope.launch { memory.add(text) }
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
