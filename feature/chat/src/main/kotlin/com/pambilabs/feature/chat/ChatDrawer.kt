package com.pambilabs.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.chat.ChatSummary
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.designsystem.PambiWordmark

/**
 * The menu on the left, as in ChatGPT: a button for a new chat, then every past chat grouped by when it was last
 * used. A chat with work going on shows it, so a task running in the background can be found and opened.
 */
@Composable
fun ChatHistoryDrawer(
    selectedChatId: String?,
    onNewChat: () -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenHealth: (() -> Unit)? = null,
    viewModel: ChatHistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ChatHistoryContent(
        state = state,
        selectedChatId = selectedChatId,
        onNewChat = onNewChat,
        onOpenChat = onOpenChat,
        onDelete = viewModel::onDeleteClicked,
        modifier = modifier,
        onOpenHealth = onOpenHealth,
    )
    state.deleting?.let { summary ->
        AlertDialog(
            onDismissRequest = viewModel::onDeleteDismissed,
            title = { Text(stringResource(R.string.chats_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.chats_delete_body,
                        summary.label(stringResource(R.string.chats_untitled)),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        // Deleting the chat being read starts a new one, rather than leaving a deleted chat open.
                        viewModel.onDeleteConfirmed { gone -> if (gone == selectedChatId) onNewChat() }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.chats_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onDeleteDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.chats_cancel))
                }
            },
        )
    }
}

@Composable
internal fun ChatHistoryContent(
    state: ChatHistoryUiState,
    selectedChatId: String?,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onDelete: (ChatSummary) -> Unit,
    modifier: Modifier = Modifier,
    onOpenHealth: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp).semantics { heading() },
        ) {
            PambiWordmark(height = 26.dp, contentDescription = stringResource(R.string.chat_title))
        }
        // Quiet, like the apps people already know: one row, not a loud button.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onNewChat)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 16.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_new_chat),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.chats_new),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 14.dp),
            )
        }
        // Health: prescriptions, medicine reminders and the emergency card.
        if (onOpenHealth != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClick = onOpenHealth)
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 16.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_health),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.chats_health),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 14.dp),
                )
            }
        }
        state.notice?.let {
            Text(
                text =
                    stringResource(
                        if (it == DeleteNotice.Busy) R.string.chats_delete_busy else R.string.chats_delete_offline,
                    ),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier =
                    Modifier
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                !state.loaded -> {
                    Unit
                }

                state.isEmpty -> {
                    Text(
                        text = stringResource(R.string.chats_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        state.groups.forEach { group ->
                            item(key = "header-${group.recency}") { GroupHeader(group.recency) }
                            items(group.chats, key = { it.id }) { chat ->
                                ChatItem(chat, chat.id == selectedChatId, onOpenChat, onDelete)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(recency: Recency) {
    val label =
        when (recency) {
            Recency.Today -> R.string.chats_today
            Recency.Yesterday -> R.string.chats_yesterday
            Recency.Last7Days -> R.string.chats_last_7_days
            Recency.Older -> R.string.chats_older
        }
    // Small tags are set in the mono face, in capitals, as on the website.
    Text(
        text = stringResource(label).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp).semantics { heading() },
    )
}

@Composable
private fun ChatItem(
    chat: ChatSummary,
    selected: Boolean,
    onOpen: (String) -> Unit,
    onDelete: (ChatSummary) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { this.selected = selected }
                .clickable(role = Role.Button) { onOpen(chat.id) },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 52.dp).padding(start = 16.dp),
        ) {
            Text(
                text = chat.label(stringResource(R.string.chats_untitled)),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // Work going on in this chat while the user is elsewhere: working, or waiting for them.
            when (chat.status) {
                TaskStatus.Working -> {
                    StatusLabel(
                        R.string.chat_task_working,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                TaskStatus.NeedsYou -> {
                    StatusLabel(R.string.chat_task_needs_you, MaterialTheme.colorScheme.tertiary)
                }

                else -> {
                    Unit
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more),
                        contentDescription = stringResource(R.string.chats_options),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chats_delete), color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete(chat)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusLabel(
    label: Int,
    color: Color,
) {
    Text(
        text = stringResource(label).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier.padding(start = 8.dp),
    )
}

/** A chat is named by what was first asked; one started elsewhere has no title yet, so show its latest words. */
private fun ChatSummary.label(fallback: String): String =
    title.ifBlank { lastText.orEmpty().trim() }.ifBlank { fallback }
