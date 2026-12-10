package com.myai.feature.settings

import com.myai.core.model.MemoryFact
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myai.core.model.DEFAULT_SYSTEM_PROMPT
import com.myai.core.model.ThemeMode
import com.myai.core.ui.AiMode
import com.myai.core.ui.BannerKind
import com.myai.core.ui.ChoicePills
import com.myai.core.ui.ConfirmDialog
import com.myai.core.ui.InlineBanner
import com.myai.core.ui.ModeSelector
import com.myai.core.ui.SectionHeader
import com.myai.core.ui.SettingsDivider
import com.myai.core.ui.SettingsGroup
import com.myai.core.ui.SettingsSliderRow
import com.myai.core.ui.SettingsSwitchRow
import com.myai.core.ui.Spacing
import com.myai.core.ui.TextInputDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    var confirmDeleteChats by remember { mutableStateOf(false) }
    var confirmClearMemory by remember { mutableStateOf(false) }
    var addingFact by remember { mutableStateOf(false) }
    var editingFact by remember { mutableStateOf<MemoryFact?>(null) }
    var editingPrompt by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = Spacing.contentMaxWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            ) {
                state.message?.let { m ->
                    item { InlineBanner(m, BannerKind.INFO, Modifier.padding(top = 8.dp), onDismiss = vm::dismissMessage) }
                }

                // ---- AI mode -------------------------------------------------------------
                item { SectionHeader("AI mode") }
                item {
                    ModeSelector(
                        selected = if (s.offlineOnly) AiMode.OFFLINE else AiMode.ONLINE,
                        onSelect = { m -> vm.update { it.copy(offlineOnly = m == AiMode.OFFLINE) } },
                        onlineHint = if (s.offlineOnly) {
                            "Offline-only is on. MY AI never contacts a server to answer you."
                        } else {
                            "Online is allowed, but only to a server you add below. A chat uses it only if you pick one of its models. There is no automatic fallback."
                        },
                    )
                }

                // ---- Appearance ----------------------------------------------------------
                item { SectionHeader("Appearance") }
                item {
                    SettingsGroup {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Theme", style = MaterialTheme.typography.bodyLarge)
                            ChoicePills(
                                options = ThemeMode.entries.map { it to it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                                selected = s.themeMode,
                                onSelect = { mode -> vm.update { it.copy(themeMode = mode) } },
                            )
                        }
                    }
                }

                // ---- Model behaviour -----------------------------------------------------
                item { SectionHeader("On-device model") }
                item {
                    SettingsGroup {
                        SettingsSliderRow("Creativity", "%.2f".format(s.temperature), s.temperature, 0f..1.5f) { v ->
                            vm.update { it.copy(temperature = v) }
                        }
                        SettingsDivider()
                        SettingsSliderRow("Max reply length", "${s.maxNewTokens} tokens", s.maxNewTokens.toFloat(), 64f..2048f) { v ->
                            vm.update { it.copy(maxNewTokens = ((v / 32).toInt() * 32).coerceAtLeast(64)) }
                        }
                        SettingsDivider()
                        SettingsSliderRow("CPU threads", "${s.threads}", s.threads.toFloat(), 1f..8f, steps = 6) { v ->
                            vm.update { it.copy(threads = v.toInt().coerceIn(1, 8)) }
                        }
                        SettingsDivider()
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Context window", style = MaterialTheme.typography.bodyLarge)
                            ChoicePills(
                                options = listOf(1024, 2048, 4096).map { it to "$it" },
                                selected = s.contextWindow,
                                onSelect = { n -> vm.update { it.copy(contextWindow = n) } },
                            )
                            Text(
                                "Larger windows remember more of a chat but use more RAM and are slower.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SettingsDivider()
                        ActionRow("System prompt", "Instructions the AI always follows") { editingPrompt = true }
                    }
                }

                // ---- Memory --------------------------------------------------------------
                item { SectionHeader("Memory") }
                item {
                    SettingsGroup {
                        SettingsSwitchRow("Use memory in chats", "Notes below are sent to the model with each reply. Off = none are used. Nothing is ever saved automatically.", s.memoryEnabled) { on ->
                            vm.update { it.copy(memoryEnabled = on) }
                        }
                        state.facts.forEach { f ->
                            SettingsDivider()
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(f.content, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = f.enabled, onCheckedChange = { vm.setFactEnabled(f.id, it) })
                                IconButton(onClick = { editingFact = f }) { Icon(Icons.Rounded.Edit, "Edit note") }
                                IconButton(onClick = { vm.deleteFact(f.id) }) { Icon(Icons.Rounded.DeleteOutline, "Delete fact") }
                            }
                        }
                        SettingsDivider()
                        ActionRow("Add a memory fact", null) { addingFact = true }
                    }
                }

                // ---- Voice ---------------------------------------------------------------
                item { SectionHeader("Voice input") }
                item {
                    SettingsGroup {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Speech input language", style = MaterialTheme.typography.bodyLarge)
                            ChoicePills(
                                options = listOf<Pair<String?, String>>(
                                    null to "Auto",
                                    "en-US" to "English",
                                    "ur-PK" to "Urdu",
                                    "en-IN" to "Roman Urdu",
                                ),
                                selected = s.sttLocale,
                                onSelect = { tag -> vm.update { it.copy(sttLocale = tag) } },
                            )
                            Text(
                                "Urdu is written in Urdu script. Roman Urdu has no recognizer of its own: it uses the English (India) " +
                                    "recognizer, which only approximates it. Offline use needs the language pack installed in your " +
                                    "phone's voice settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SettingsDivider()
                        SettingsSwitchRow(
                            "On-device recognition only",
                            "Android 13 or newer: never use a network recognizer. On older Android the phone may still use its " +
                                "speech service (for example Google's) if the offline pack is missing.",
                            s.sttOnDeviceOnly,
                        ) { on -> vm.update { it.copy(sttOnDeviceOnly = on) } }
                        SettingsDivider()
                        SettingsSwitchRow(
                            "Send voice messages automatically",
                            "Off: the recognised text stays in the message box so you can check it first.",
                            s.voiceAutoSend,
                        ) { on -> vm.update { it.copy(voiceAutoSend = on) } }
                    }
                }

                item { SectionHeader("Voice output") }
                item {
                    var pickingVoice by remember { mutableStateOf(false) }
                    val voices by vm.voices.collectAsStateWithLifecycle()
                    val ctx = LocalContext.current
                    SettingsGroup {
                        SettingsSwitchRow("Read replies aloud", "Speaks each new reply with the Android text-to-speech engine.", s.ttsEnabled) { on ->
                            vm.update { it.copy(ttsEnabled = on) }
                        }
                        SettingsDivider()
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Voice language", style = MaterialTheme.typography.bodyLarge)
                            ChoicePills(
                                options = listOf<Pair<String?, String>>(
                                    null to "Same as reply",
                                    "en-US" to "English",
                                    "ur-PK" to "Urdu",
                                    "en-IN" to "Roman Urdu",
                                ),
                                selected = s.ttsLocale,
                                onSelect = { tag -> vm.update { it.copy(ttsLocale = tag, ttsVoice = null) } },
                            )
                            Text(
                                "Roman Urdu is read by an English (India) voice. Urdu needs an Urdu voice installed on the phone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SettingsDivider()
                        ActionRow("Voice", s.ttsVoice ?: "Default voice for the language") {
                            vm.loadVoices()
                            pickingVoice = true
                        }
                        SettingsDivider()
                        SettingsSliderRow("Speed", "%.1fx".format(s.ttsRate), s.ttsRate, 0.5f..2.0f, steps = 14) { v ->
                            vm.update { it.copy(ttsRate = v) }
                        }
                        SettingsSliderRow("Pitch", "%.1f".format(s.ttsPitch), s.ttsPitch, 0.5f..2.0f, steps = 14) { v ->
                            vm.update { it.copy(ttsPitch = v) }
                        }
                        SettingsDivider()
                        ActionRow("Play a sample", null) { vm.playSample() }
                        SettingsDivider()
                        ActionRow("Install or manage voices", "Opens the phone's text-to-speech settings") {
                            val install = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try {
                                ctx.startActivity(install)
                            } catch (e: android.content.ActivityNotFoundException) {
                                try {
                                    ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (e2: android.content.ActivityNotFoundException) {
                                    // nothing on this phone can open it; the sample button still shows what is installed
                                }
                            }
                        }
                    }
                    if (pickingVoice) {
                        val language = s.ttsLocale?.substringBefore('-')
                        val shown = voices.filter { language == null || it.localeTag.substringBefore('-') == language }
                        AlertDialog(
                            onDismissRequest = { pickingVoice = false },
                            title = { Text("Choose a voice") },
                            text = {
                                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                                    item {
                                        TextButton(onClick = { vm.update { it.copy(ttsVoice = null) }; pickingVoice = false }) {
                                            Text("Default voice for the language")
                                        }
                                    }
                                    if (shown.isEmpty()) {
                                        item {
                                            Text(
                                                "No installed voices found for this language.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    items(shown, key = { it.id }) { v ->
                                        TextButton(onClick = { vm.update { it.copy(ttsVoice = v.id) }; pickingVoice = false }) {
                                            Text(v.displayName + " (" + v.id + ")" + if (v.requiresNetwork) " · needs internet" else "")
                                        }
                                    }
                                }
                            },
                            confirmButton = { TextButton(onClick = { pickingVoice = false }) { Text("Close") } },
                        )
                    }
                }

                // ---- Privacy -------------------------------------------------------------
                item { SectionHeader("Privacy") }
                item {
                    SettingsGroup {
                        Text(
                            "Chats, memory and models stay on this device. Memory features work fully offline. No analytics, no account, no cloud backup.",
                            Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SettingsDivider()
                        ActionRow("Delete all chats", null, destructive = true) { confirmDeleteChats = true }
                        SettingsDivider()
                        ActionRow("Clear memory notes", null, destructive = true) { confirmClearMemory = true }
                    }
                }

                // ---- Your own server -----------------------------------------------------
                if (!s.offlineOnly) {
                    item { SectionHeader("Your own server") }
                    item {
                        SettingsGroup {
                            Text(
                                "Connect an OpenAI-compatible server that you run yourself, for example llama.cpp's llama-server on your PC. No third-party AI service is used.",
                                Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            state.providers.forEach { p ->
                                SettingsDivider()
                                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                                        Text(p.baseUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { vm.deleteServer(p.id) }) { Icon(Icons.Rounded.DeleteOutline, "Remove server ${p.name}") }
                                }
                            }
                            SettingsDivider()
                            AddServerForm(onAdd = vm::addServer)
                        }
                    }
                }
                item { Box(Modifier.navigationBarsPadding()) }
            }
        }
    }

    if (confirmDeleteChats) {
        ConfirmDialog("Delete all chats?", "Every conversation on this device will be removed.", "Delete",
            { confirmDeleteChats = false }) { vm.deleteAllChats(); confirmDeleteChats = false }
    }
    if (confirmClearMemory) {
        ConfirmDialog("Clear memory?", "All saved memory notes will be removed. Your chats are not affected.", "Clear",
            { confirmClearMemory = false }) { vm.clearMemory(); confirmClearMemory = false }
    }
    if (addingFact) {
        TextInputDialog("Add a memory fact", "e.g. I prefer Roman Urdu", onDismiss = { addingFact = false },
            onConfirm = { vm.addFact(it); addingFact = false })
    }
    editingFact?.let { f ->
        TextInputDialog("Edit memory note", "Note", initial = f.content, onDismiss = { editingFact = null },
            onConfirm = { vm.editFact(f.id, it); editingFact = null })
    }
    if (editingPrompt) {
        TextInputDialog("System prompt", "Instructions for the AI", initial = s.systemPrompt, singleLine = false,
            onDismiss = { editingPrompt = false },
            onConfirm = { text -> vm.update { it.copy(systemPrompt = text.ifBlank { DEFAULT_SYSTEM_PROMPT }) }; editingPrompt = false })
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String?, destructive: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AddServerForm(onAdd: (name: String, url: String, model: String, token: String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(url, { url = it }, label = { Text("Server URL (e.g. http://192.168.1.20:8080)") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(model, { model = it }, label = { Text("Model name on the server") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(token, { token = it }, label = { Text("Access token (optional)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Button(onClick = { onAdd(name, url, model, token); token = "" }, Modifier.fillMaxWidth()) { Text("Add server") }
    }
}
