package com.myai.feature.models

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource
import com.myai.core.ui.AiMode
import com.myai.core.ui.BannerKind
import com.myai.core.ui.ConfirmDialog
import com.myai.core.ui.EmptyState
import com.myai.core.ui.InlineBanner
import com.myai.core.ui.ModeSelector
import com.myai.core.ui.ModelCard
import com.myai.core.ui.ProgressCard
import com.myai.core.ui.Spacing

private fun ModelInfo.mode() = if (source == ModelSource.LOCAL_GGUF) AiMode.OFFLINE else AiMode.ONLINE

/**
 * Model selection screen. The segmented control filters the list into "On device" (GGUF files run by
 * llama.cpp) and "Your server" (models registered from Settings). The selected card is the default
 * model for new chats. [onOpenSettings] is optional so the skeleton's call site still compiles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(onBack: () -> Unit, onOpenSettings: () -> Unit = {}, vm: ModelsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var licenseNotice by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showDownload by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ModelInfo?>(null) }
    var mode by remember { mutableStateOf(AiMode.OFFLINE) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri.toString())
    }
    var visionTarget by remember { mutableStateOf<ModelInfo?>(null) }
    val visionPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = visionTarget
        visionTarget = null
        if (uri != null && target != null) vm.attachVision(target, uri.toString())
    }
    val shown = state.models.filter { it.mode() == mode }
    val busy = state.importing || state.download != null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Models") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = Spacing.contentMaxWidth).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    ModeSelector(
                        selected = mode,
                        onSelect = { mode = it },
                        onlineHint = if (mode == AiMode.OFFLINE) {
                            "Open-source GGUF models run on your phone with llama.cpp. No account, key or internet needed."
                        } else {
                            "Models served by a server you run yourself. Nothing is sent unless Offline-only is off in Settings."
                        },
                    )
                }
                if (state.lowRam) {
                    item {
                        InlineBanner(
                            "This device reports ${Formatter.formatShortFileSize(context, state.totalRamBytes)} of RAM. " +
                                "MY AI supports 6 GB or more. Use a small model (about 1B parameters) or expect crashes.",
                            BannerKind.WARNING,
                        )
                    }
                }
                state.message?.let { msg ->
                    item { InlineBanner(msg, BannerKind.INFO, onDismiss = vm::dismissMessage) }
                }
                if (mode == AiMode.OFFLINE) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !busy,
                                onClick = { licenseNotice = { picker.launch(arrayOf("*/*")) } },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.FileUpload, null)
                                Text("Import .gguf", Modifier.padding(start = 8.dp))
                            }
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { licenseNotice = { showDownload = true } },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Download, null)
                                Text("From link", Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    if (state.importing) {
                        item { ProgressCard("Importing model", "Copying into app storage. Large files take a minute.", null) }
                    }
                    state.download?.let { d ->
                        item {
                            ProgressCard(
                                title = "Downloading",
                                detail = Formatter.formatShortFileSize(context, d.bytes) +
                                    if (d.total > 0) " of ${Formatter.formatShortFileSize(context, d.total)}" else "",
                                progress = if (d.total > 0) d.bytes.toFloat() / d.total else null,
                                action = { TextButton(onClick = vm::cancelDownload) { Text("Pause") } },
                            )
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                            if (mode == AiMode.OFFLINE) {
                                EmptyState(
                                    icon = Icons.Rounded.Storage,
                                    title = "No on-device models",
                                    body = "Import a .gguf file or download one from a link you trust. Small instruct models (1B to 3B, Q4) suit a 6 GB phone.",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                EmptyState(
                                    icon = Icons.Rounded.Cloud,
                                    title = "No server models",
                                    body = "Add an OpenAI-compatible server that you run, for example llama-server on your PC, in Settings.",
                                    actionLabel = "Open Settings",
                                    onAction = onOpenSettings,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
                if (mode == AiMode.OFFLINE && shown.isNotEmpty()) {
                    item {
                        Text(
                            "To ask about pictures, use a vision-language model and add its matching mmproj .gguf file " +
                                "(tap the picture button on the model). Both files must come from the same model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(shown, key = { it.id }) { m ->
                    ModelCard(
                        name = m.displayName,
                        details = listOfNotNull(m.quantization, m.sizeBytes?.let { Formatter.formatShortFileSize(context, it) }).joinToString(" · "),
                        mode = m.mode(),
                        selected = m.id == state.defaultModelId,
                        supportsImages = m.supportsImages,
                        badge = if (m.id == state.defaultModelId) "Default" else null,
                        onClick = { vm.setDefault(m.id) },
                        trailing = {
                            if (m.source == ModelSource.LOCAL_GGUF) {
                                if (m.supportsImages) {
                                    IconButton(onClick = { vm.removeVision(m) }) {
                                        Icon(Icons.Rounded.BrokenImage, "Remove image support from ${m.displayName}")
                                    }
                                } else {
                                    IconButton(onClick = {
                                        visionTarget = m
                                        visionPicker.launch(arrayOf("*/*"))
                                    }) { Icon(Icons.Rounded.AddPhotoAlternate, "Add image support to ${m.displayName}") }
                                }
                            }
                            IconButton(onClick = { removing = m }) { Icon(Icons.Rounded.DeleteOutline, "Remove ${m.displayName}") }
                        },
                    )
                }
            }
        }
    }

    licenseNotice?.let { proceed ->
        ConfirmDialog(
            title = "Check the model licence",
            text = "Each model has its own licence (for example Apache-2.0, MIT or a community licence). " +
                "MY AI does not bundle models. Make sure you are allowed to use the file you choose.",
            confirmText = "Continue",
            onDismiss = { licenseNotice = null },
            onConfirm = { licenseNotice = null; proceed() },
        )
    }
    if (showDownload) {
        DownloadDialog(onDismiss = { showDownload = false }, onStart = { url, sha -> showDownload = false; vm.startDownload(url, sha) })
    }
    removing?.let { m ->
        ConfirmDialog(
            title = "Remove model?",
            text = "${m.displayName} will be removed" + if (m.source == ModelSource.LOCAL_GGUF) " and its file deleted." else ".",
            confirmText = "Remove",
            onDismiss = { removing = null },
            onConfirm = { vm.remove(m); removing = null },
        )
    }
}

@Composable
private fun DownloadDialog(onDismiss: () -> Unit, onStart: (String, String?) -> Unit) {
    var url by remember { mutableStateOf("") }
    var sha by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download a model") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paste a direct https:// link to a .gguf file.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(url, { url = it }, label = { Text("https:// link") }, singleLine = true)
                OutlinedTextField(sha, { sha = it }, label = { Text("SHA-256 (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = url.startsWith("https://"), onClick = { onStart(url.trim(), sha.trim().ifEmpty { null }) }) { Text("Download") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
