package com.myai.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource
import com.myai.core.model.Role
import com.myai.core.ui.AiMode
import com.myai.core.ui.BannerKind
import com.myai.core.ui.ChatComposer
import com.myai.core.ui.EmptyState
import com.myai.core.ui.InlineBanner
import com.myai.core.ui.MarkdownText
import com.myai.core.ui.MessageAction
import com.myai.core.ui.ModeChip
import com.myai.core.ui.ModeSelector
import com.myai.core.ui.ModelCard
import com.myai.core.ui.MyAiLogo
import com.myai.core.ui.Spacing
import com.myai.core.ui.TypingIndicator
import com.myai.core.ui.UserBubble

private fun ModelInfo.mode() = if (source == ModelSource.LOCAL_GGUF) AiMode.OFFLINE else AiMode.ONLINE

/**
 * Chat screen. Same signature and ViewModel contract as the skeleton.
 * The offline/online choice is the model's source: picking a model from the "On device" tab runs it
 * locally, picking one from "Your server" sends the chat to the server the user configured.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    vm: ChatViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showPicker by remember { mutableStateOf(false) }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startListening()
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.attachImage(uri.toString())
    }

    val listState = rememberLazyListState()
    val lastLength = state.messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(state.messages.size, lastLength) {
        if (state.messages.isNotEmpty()) listState.scrollToItem(state.messages.lastIndex)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            state.conversation?.title ?: "",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val m = state.activeModel
                        ModeChip(
                            mode = m?.mode() ?: AiMode.OFFLINE,
                            label = (m?.displayName ?: "Select a model") + "  ▾",
                            onClick = { showPicker = true },
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.navigationBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                    state.error?.let { err ->
                        InlineBanner(
                            err,
                            BannerKind.ERROR,
                            Modifier.widthIn(max = Spacing.contentMaxWidth).padding(horizontal = 12.dp, vertical = 4.dp),
                            onDismiss = vm::dismissError,
                        )
                    }
                    if (state.listening) {
                        Text("Listening…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }
                    ChatComposer(
                        value = state.input,
                        onValueChange = vm::onInputChange,
                        onSend = vm::send,
                        onStop = vm::stopGeneration,
                        isGenerating = state.isGenerating,
                        modifier = Modifier.widthIn(max = Spacing.contentMaxWidth).padding(horizontal = 12.dp, vertical = 8.dp),
                        attachments = state.pendingAttachments.mapIndexed { i, a -> a.id to "Image ${i + 1}" },
                        onRemoveAttachment = vm::removeAttachment,
                        onAttach = if (state.activeModel?.supportsImages == true) {
                            { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        } else null,
                        onMic = if (state.micAvailable) {
                            {
                                if (state.listening) {
                                    vm.stopListening()
                                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                    PackageManager.PERMISSION_GRANTED
                                ) {
                                    vm.startListening()
                                } else {
                                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        } else null,
                        listening = state.listening,
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when {
                state.models.isEmpty() -> EmptyState(
                    icon = Icons.Rounded.Storage,
                    title = "No model installed",
                    body = "MY AI runs open GGUF models on your device. Import a .gguf file or download one from a link you trust. Nothing is sent to any AI service.",
                    actionLabel = "Add a model",
                    onAction = onOpenModels,
                )
                state.messages.isEmpty() -> ChatEmpty(state.activeModel)
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.widthIn(max = Spacing.contentMaxWidth).fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    val lastAssistantId = state.messages.lastOrNull { it.role == Role.ASSISTANT }?.id
                    items(state.messages, key = { it.id }) { m ->
                        MessageItem(
                            message = m,
                            isLastAssistant = m.id == lastAssistantId && !state.isGenerating,
                            speaking = state.speakingMessageId == m.id,
                            onSpeak = { vm.toggleSpeak(m) },
                            onRegenerate = vm::regenerateLast,
                        )
                    }
                }
            }
        }
    }

    if (showPicker) {
        ModelPickerSheet(
            models = state.models,
            active = state.activeModel,
            onSelect = { vm.setModel(it.id); showPicker = false },
            onManage = { showPicker = false; onOpenModels() },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun ChatEmpty(active: ModelInfo?) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        MyAiLogo(size = 56.dp)
        Text("How can I help?", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineMedium)
        val mode = active?.mode() ?: AiMode.OFFLINE
        ModeChip(mode, Modifier.padding(top = 12.dp))
        Text(
            if (mode == AiMode.OFFLINE) "Answers are generated on this phone. Nothing leaves it."
            else "Answers come from the server you set up, not from this phone.",
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Model + mode picker
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerSheet(
    models: List<ModelInfo>,
    active: ModelInfo?,
    onSelect: (ModelInfo) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(active?.mode() ?: AiMode.OFFLINE) }
    val shown = models.filter { it.mode() == mode }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Choose a model", style = MaterialTheme.typography.titleLarge)
            ModeSelector(
                selected = mode,
                onSelect = { mode = it },
                onlineHint = if (mode == AiMode.ONLINE) "Chats go to a server you run yourself. Turn off Offline-only in Settings to use it." else
                    "Runs on this phone with llama.cpp. Works in airplane mode.",
            )
            if (shown.isEmpty()) {
                Text(
                    if (mode == AiMode.OFFLINE) "No on-device model yet." else "No server model yet. Add a server in Settings, then pick it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            shown.forEach { m ->
                ModelCard(
                    name = m.displayName,
                    details = listOfNotNull(m.quantization, m.sizeBytes?.let { Formatter.formatShortFileSize(context, it) }).joinToString(" · "),
                    mode = m.mode(),
                    selected = m.id == active?.id,
                    supportsImages = m.supportsImages,
                    onClick = { onSelect(m) },
                )
            }
            OutlinedButton(onClick = onManage, Modifier.fillMaxWidth()) { Text("Manage models") }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Messages
// ---------------------------------------------------------------------------------------------

@Composable
private fun MessageItem(
    message: Message,
    isLastAssistant: Boolean,
    speaking: Boolean,
    onSpeak: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    if (message.role == Role.USER) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (message.attachments.isNotEmpty()) {
                Text(
                    "${message.attachments.size} image" + if (message.attachments.size > 1) "s" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            UserBubble(message.content)
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        if (message.status == MessageStatus.STREAMING && message.content.isEmpty()) {
            TypingIndicator()
        } else {
            MarkdownText(message.content)
        }
        when (message.status) {
            MessageStatus.ERROR -> InlineBanner(
                message.errorMessage ?: "Something went wrong.",
                BannerKind.ERROR,
                Modifier.padding(top = 8.dp),
                actionLabel = if (isLastAssistant) "Retry" else null,
                onAction = if (isLastAssistant) onRegenerate else null,
            )
            MessageStatus.INTERRUPTED -> Text(
                "Stopped",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> Unit
        }
        if (message.status != MessageStatus.STREAMING && message.content.isNotEmpty()) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                MessageAction(Icons.Rounded.ContentCopy, "Copy", { clipboard.setText(AnnotatedString(message.content)) })
                MessageAction(
                    if (speaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    if (speaking) "Stop speaking" else "Read aloud",
                    onSpeak,
                    active = speaking,
                )
                if (isLastAssistant) MessageAction(Icons.Rounded.Refresh, "Regenerate", onRegenerate)
                message.stats?.takeIf { it.tokensPerSec > 0 }?.let {
                    Text(
                        "%.1f tok/s".format(it.tokensPerSec),
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
