package com.myai.feature.conversations

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myai.core.model.Conversation
import com.myai.core.ui.ConfirmDialog
import com.myai.core.ui.EmptyState
import com.myai.core.ui.MyAiLogo
import com.myai.core.ui.Spacing
import com.myai.core.ui.TextInputDialog
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Home screen + chat history sidebar.
 *
 * Phones: the sidebar is a modal drawer opened by the menu button or an edge swipe.
 * Tablets / foldables (>= 840dp wide): the sidebar is permanently visible next to the home content.
 * Signature and ViewModel are unchanged from the skeleton, so navigation needs no change.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    onOpenChat: (String) -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: ConversationsViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<Conversation?>(null) }
    var deleting by remember { mutableStateOf<Conversation?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val actions = HistoryActions(
        onOpen = { id -> scope.launch { drawerState.close() }; onOpenChat(id) },
        onNewChat = { scope.launch { drawerState.close() }; vm.newChat(onOpenChat) },
        onModels = { scope.launch { drawerState.close() }; onOpenModels() },
        onSettings = { scope.launch { drawerState.close() }; onOpenSettings() },
        onQuery = vm::setQuery,
        onPin = { c -> vm.setPinned(c.id, !c.pinned) },
        onRename = { renaming = it },
        onDelete = { deleting = it },
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val permanent = maxWidth >= Spacing.expandedBreakpoint
        if (permanent) {
            Row(Modifier.fillMaxSize()) {
                Surface(Modifier.width(320.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    HistorySidebar(state, actions)
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                HomeContent(state, actions, showMenu = false, onMenu = {}, Modifier.weight(1f))
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        modifier = Modifier.widthIn(max = 340.dp),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) { HistorySidebar(state, actions) }
                },
            ) {
                HomeContent(state, actions, showMenu = true, onMenu = { scope.launch { drawerState.open() } }, Modifier.fillMaxSize())
            }
        }
    }

    renaming?.let { c ->
        TextInputDialog(
            title = "Rename chat",
            label = "Title",
            initial = c.title,
            onDismiss = { renaming = null },
            onConfirm = { vm.rename(c.id, it); renaming = null },
        )
    }
    deleting?.let { c ->
        ConfirmDialog(
            title = "Delete chat?",
            text = "\"${c.title}\" and all its messages will be removed from this device.",
            confirmText = "Delete",
            onDismiss = { deleting = null },
            onConfirm = { vm.delete(c.id); deleting = null },
        )
    }
}

private class HistoryActions(
    val onOpen: (String) -> Unit,
    val onNewChat: () -> Unit,
    val onModels: () -> Unit,
    val onSettings: () -> Unit,
    val onQuery: (String) -> Unit,
    val onPin: (Conversation) -> Unit,
    val onRename: (Conversation) -> Unit,
    val onDelete: (Conversation) -> Unit,
)

// ---------------------------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(
    state: ConversationsUiState,
    actions: HistoryActions,
    showMenu: Boolean,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    if (showMenu) IconButton(onClick = onMenu) { Icon(Icons.Rounded.Menu, "Open chat history") }
                },
                title = { if (showMenu) Text("MY AI", style = MaterialTheme.typography.titleMedium) },
                actions = {
                    IconButton(onClick = actions.onNewChat) { Icon(Icons.Rounded.Add, "New chat") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = Spacing.contentMaxWidth).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.padding(top = 48.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    MyAiLogo(size = 64.dp)
                    Text("How can I help?", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineLarge)
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Private by default. Runs on your phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Looks like the composer so the next step is obvious; it only starts a new chat.
                Surface(
                    onClick = actions.onNewChat,
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Message MY AI", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }

                if (!state.hasModels) {
                    Surface(
                        Modifier.padding(top = 16.dp).fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Add a model to start", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                "MY AI needs a GGUF model file on your device. It works fully offline with no account or API key.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Button(onClick = actions.onModels) { Text("Open Models") }
                        }
                    }
                }

                // On phones the sidebar is hidden, so show the latest chats here. On tablets the sidebar has them.
                if (showMenu && state.conversations.isNotEmpty() && state.query.isBlank()) {
                    Text(
                        "RECENT",
                        Modifier.fillMaxWidth().padding(start = 4.dp, top = 28.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.conversations.take(4).forEach { c -> ConversationRow(c, actions, modifier = Modifier.fillMaxWidth()) }
                }
                Box(Modifier.navigationBarsPadding().padding(bottom = 24.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Sidebar
// ---------------------------------------------------------------------------------------------

private sealed interface HistoryRow {
    data class Header(val title: String) : HistoryRow
    data class Item(val conversation: Conversation) : HistoryRow
}

private fun groupHistory(list: List<Conversation>, searching: Boolean): List<HistoryRow> {
    if (searching) return listOf<HistoryRow>(HistoryRow.Header("Results")) + list.map { HistoryRow.Item(it) }
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val startToday = cal.timeInMillis
    cal.add(Calendar.DAY_OF_YEAR, -1)
    val startYesterday = cal.timeInMillis
    cal.add(Calendar.DAY_OF_YEAR, -6)
    val startWeek = cal.timeInMillis

    fun label(c: Conversation): String = when {
        c.pinned -> "Pinned"
        c.updatedAt >= startToday -> "Today"
        c.updatedAt >= startYesterday -> "Yesterday"
        c.updatedAt >= startWeek -> "Previous 7 days"
        else -> "Older"
    }
    val grouped = list.groupBy(::label)
    return buildList {
        listOf("Pinned", "Today", "Yesterday", "Previous 7 days", "Older").forEach { name ->
            val items = grouped[name].orEmpty()
            if (items.isNotEmpty()) {
                add(HistoryRow.Header(name))
                items.forEach { add(HistoryRow.Item(it)) }
            }
        }
    }
}

@Composable
private fun HistorySidebar(state: ConversationsUiState, actions: HistoryActions) {
    val rows = remember(state.conversations, state.query) { groupHistory(state.conversations, state.query.isNotBlank()) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MyAiLogo(size = 32.dp)
            Text("MY AI", style = MaterialTheme.typography.titleLarge)
        }
        Button(
            onClick = actions.onNewChat,
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
            Text("New chat", Modifier.padding(start = 8.dp))
        }
        SearchField(state.query, actions.onQuery, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))

        Box(Modifier.weight(1f)) {
            if (state.conversations.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.ChatBubbleOutline,
                    title = if (state.query.isBlank()) "No chats yet" else "No matching chats",
                    body = if (state.query.isBlank()) "Your conversations will appear here." else "Try a different word.",
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(rows, key = { r ->
                        when (r) {
                            is HistoryRow.Header -> "h:${r.title}"
                            is HistoryRow.Item -> r.conversation.id
                        }
                    }) { r ->
                        when (r) {
                            is HistoryRow.Header -> Text(
                                r.title.uppercase(),
                                Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            is HistoryRow.Item -> ConversationRow(
                                r.conversation, actions, Modifier.padding(horizontal = 8.dp),
                                snippet = state.snippets[r.conversation.id],
                            )
                        }
                    }
                }
            }
        }

        Column(Modifier.navigationBarsPadding().padding(8.dp)) {
            FooterLink(Icons.Rounded.Storage, "Models", actions.onModels)
            FooterLink(Icons.Rounded.Settings, "Settings", actions.onSettings)
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = query,
        onValueChange = onQuery,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text("Search chats") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, "Clear search") }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun FooterLink(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ConversationRow(
    c: Conversation,
    actions: HistoryActions,
    modifier: Modifier = Modifier,
    snippet: String? = null,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable { actions.onOpen(c.id) }
            .heightIn(min = 48.dp)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (c.pinned) {
            Icon(Icons.Rounded.PushPin, "Pinned", Modifier.padding(end = 10.dp).size(16.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            Text(
                c.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            )
            if (!snippet.isNullOrBlank()) {
                Text(
                    snippet.replace('\n', ' '),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, "Options for ${c.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(if (c.pinned) "Unpin" else "Pin") }, onClick = { menu = false; actions.onPin(c) })
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; actions.onRename(c) })
                DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; actions.onDelete(c) },
                )
            }
        }
    }
}
