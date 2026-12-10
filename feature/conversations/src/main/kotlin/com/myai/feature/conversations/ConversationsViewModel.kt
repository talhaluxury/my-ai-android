package com.myai.feature.conversations

import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myai.core.domain.ConversationRepository
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.SettingsRepository
import com.myai.core.model.Conversation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConversationsUiState(
    val conversations: List<Conversation> = emptyList(),
    val query: String = "",
    val hasModels: Boolean = true,
    /** conversationId -> excerpt of the newest message that matched the current search. */
    val snippets: Map<String, String> = emptyMap(),
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class ConversationsViewModel @Inject constructor(
    private val repo: ConversationRepository,
    models: ModelRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")

    // The typed text updates the field at once; the database is only queried after a short pause in typing.
    private val searchTerm = query.debounce(SEARCH_DEBOUNCE_MS).distinctUntilChanged()

    private val snippets = searchTerm.flatMapLatest { q ->
        if (q.isBlank()) {
            flowOf(emptyMap<String, String>())
        } else {
            repo.searchMessages(q).map { hits -> hits.groupBy { it.conversationId }.mapValues { it.value.first().snippet } }
                .catch { emit(emptyMap<String, String>()) }
        }
    }

    val state: StateFlow<ConversationsUiState> = combine(
        searchTerm.flatMapLatest { q -> if (q.isBlank()) repo.observeAll() else repo.search(q) },
        query,
        models.observeInstalled().map { it.isNotEmpty() },
        snippets,
    ) { list, q, hasModels, snips -> ConversationsUiState(list, q, hasModels, if (q.isBlank()) emptyMap() else snips) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ConversationsUiState())

    fun setQuery(q: String) {
        query.value = q
    }

    fun newChat(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val c = repo.create(settings.settings.first().defaultModelId)
            onCreated(c.id)
        }
    }

    fun rename(id: String, title: String) = viewModelScope.launch { repo.rename(id, title) }
    fun setPinned(id: String, pinned: Boolean) = viewModelScope.launch { repo.setPinned(id, pinned) }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}
