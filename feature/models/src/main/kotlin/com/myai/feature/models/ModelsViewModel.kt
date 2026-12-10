package com.myai.feature.models

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myai.core.domain.DownloadState
import com.myai.core.domain.ModelDownloader
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.SettingsRepository
import com.myai.core.model.ModelInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DownloadUi(val url: String, val bytes: Long, val total: Long)

data class ModelsUiState(
    val models: List<ModelInfo> = emptyList(),
    val defaultModelId: String? = null,
    val importing: Boolean = false,
    val download: DownloadUi? = null,
    val message: String? = null,
    val lowRam: Boolean = false,
    val totalRamBytes: Long = 0,
)

private data class Local(
    val importing: Boolean = false,
    val download: DownloadUi? = null,
    val message: String? = null,
)

@HiltViewModel
class ModelsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val repo: ModelRepository,
    private val downloader: ModelDownloader,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val local = MutableStateFlow(Local())
    private var downloadJob: Job? = null

    private val totalRam: Long = ActivityManager.MemoryInfo().also {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
    }.totalMem

    val state: StateFlow<ModelsUiState> = combine(repo.observeInstalled(), settings.settings, local) { models, s, l ->
        ModelsUiState(
            models = models,
            defaultModelId = s.defaultModelId,
            importing = l.importing,
            download = l.download,
            message = l.message,
            // Android reports slightly less than the marketing RAM size, so warn below 5.0 GB.
            lowRam = totalRam in 1 until 5_000_000_000L,
            totalRamBytes = totalRam,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ModelsUiState())

    fun dismissMessage() = local.update { it.copy(message = null) }

    fun importModel(uri: String) {
        local.update { it.copy(importing = true, message = null) }
        viewModelScope.launch {
            try {
                val m = repo.registerLocal(uri)
                setDefaultIfNone(m.id)
                local.update { it.copy(message = "Imported ${m.displayName}.") }
            } catch (e: Exception) {
                local.update { it.copy(message = e.message ?: "Import failed.") }
            } finally {
                local.update { it.copy(importing = false) }
            }
        }
    }

    /** Adds the vision file (mmproj .gguf) of a model so it can be asked about pictures. */
    fun attachVision(model: ModelInfo, uri: String) {
        local.update { it.copy(importing = true, message = null) }
        viewModelScope.launch {
            try {
                repo.attachMmproj(model.id, uri)
                local.update {
                    it.copy(message = "Image support added to ${model.displayName}. It is checked when you first send a picture.")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(message = e.message ?: "Could not add the vision file.") }
            } finally {
                local.update { it.copy(importing = false) }
            }
        }
    }

    fun removeVision(model: ModelInfo) {
        viewModelScope.launch {
            try {
                repo.removeMmproj(model.id)
                local.update { it.copy(message = "Image support removed from ${model.displayName}.") }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(message = e.message ?: "Could not remove the vision file.") }
            }
        }
    }

    fun startDownload(url: String, sha256: String?) {
        if (local.value.download != null) return
        local.update { it.copy(download = DownloadUi(url, 0, -1), message = null) }
        downloadJob = viewModelScope.launch {
            try {
                downloader.download(url.trim(), sha256).collect { ev ->
                    when (ev) {
                        is DownloadState.Progress -> local.update { it.copy(download = DownloadUi(url, ev.bytes, ev.total)) }
                        is DownloadState.Failed -> local.update { it.copy(message = ev.message) }
                        is DownloadState.Done -> {
                            val m = repo.registerLocalFile(ev.path)
                            setDefaultIfNone(m.id)
                            local.update { it.copy(message = "Downloaded ${m.displayName}.") }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                local.update { it.copy(message = "Download paused. Start it again with the same link to resume.") }
                throw e
            } catch (e: Exception) {
                local.update { it.copy(message = e.message ?: "Download failed.") }
            } finally {
                local.update { it.copy(download = null) }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    fun setDefault(id: String) = viewModelScope.launch { settings.update { it.copy(defaultModelId = id) } }

    fun remove(model: ModelInfo) {
        viewModelScope.launch {
            repo.remove(model.id, deleteFiles = true)
            settings.update { if (it.defaultModelId == model.id) it.copy(defaultModelId = null) else it }
        }
    }

    private suspend fun setDefaultIfNone(id: String) {
        settings.update { if (it.defaultModelId == null) it.copy(defaultModelId = id) else it }
    }
}
