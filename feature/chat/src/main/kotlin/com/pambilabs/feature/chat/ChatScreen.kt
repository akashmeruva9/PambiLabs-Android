package com.pambilabs.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus

@Composable
fun ChatRoute(
    onOpenTask: (taskId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ChatScreen(
        state = state,
        onInputChanged = viewModel::onInputChanged,
        onSend = viewModel::onSend,
        onQuickAction = viewModel::onQuickAction,
        onRetry = viewModel::onRetry,
        onOpenTask = onOpenTask,
        modifier = modifier,
    )
}

@Composable
internal fun ChatScreen(
    state: ChatUiState,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onQuickAction: (String) -> Unit,
    onRetry: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.chat_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.messages.isEmpty()) {
                EmptyState(modifier = Modifier.align(Alignment.Center))
            } else {
                MessageList(state.messages, onRetry, onOpenTask)
            }
        }
        QuickActions(onQuickAction)
        InputBar(state, onInputChanged, onSend)
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.chat_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    onRetry: (String) -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    // Newest is at the bottom: keep it in view when something arrives.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(messages, key = { it.id }) { message ->
            MessageItem(message, onRetry, onOpenTask)
        }
    }
}

@Composable
private fun MessageItem(
    message: ChatMessage,
    onRetry: (String) -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val isUser = message.sender == Sender.User
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = bubbleShape(fromUser = isUser),
            color =
                if (isUser) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            contentColor =
                if (isUser) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            // A hairline keeps the assistant's bubble visible on the light background, where paper sits on bone.
            border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        message.task?.let {
            TaskCardView(it, onClick = { onOpenTask(message.id) }, modifier = Modifier.padding(top = 8.dp))
        }
        if (isUser) SendStateLabel(message, onRetry)
    }
}

/** 18dp corners with a smaller 6dp corner at the bottom on the sender's side, as in the website's chat. */
private fun bubbleShape(fromUser: Boolean) =
    RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (fromUser) 18.dp else 6.dp,
        bottomEnd = if (fromUser) 6.dp else 18.dp,
    )

@Composable
private fun SendStateLabel(
    message: ChatMessage,
    onRetry: (String) -> Unit,
) {
    when (message.sendState) {
        SendState.Pending -> {
            StateText(R.string.chat_state_waiting)
        }

        SendState.Failed -> {
            TextButton(
                onClick = { onRetry(message.id) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_state_failed_retry),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        SendState.Sending, SendState.Sent -> {
            Unit
        }
    }
}

@Composable
private fun StateText(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, end = 4.dp),
    )
}

@Composable
private fun TaskCardView(
    task: TaskCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        // Flat with a hairline border: shadows do not show on a dark background.
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(task.status.labelRes()).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = task.status.color(),
                )
            }
            if (task.currentStep != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (task.status == TaskStatus.Working) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 12.dp).heightIn(max = 20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    // TalkBack announces each new step without the user having to look for it.
                    Text(
                        text = task.currentStep!!,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
    }
}

private fun TaskStatus.labelRes(): Int =
    when (this) {
        TaskStatus.Working -> R.string.chat_task_working
        TaskStatus.NeedsYou -> R.string.chat_task_needs_you
        TaskStatus.Done -> R.string.chat_task_done
        TaskStatus.Failed -> R.string.chat_task_failed
        TaskStatus.Cancelled -> R.string.chat_task_cancelled
        TaskStatus.Unknown -> R.string.chat_task_working
    }

// The orange accent is reserved for "needs you"; a finished task is quiet.
@Composable
private fun TaskStatus.color() =
    when (this) {
        TaskStatus.Done -> MaterialTheme.colorScheme.onSurface
        TaskStatus.Failed -> MaterialTheme.colorScheme.error
        TaskStatus.Cancelled -> MaterialTheme.colorScheme.onSurfaceVariant
        TaskStatus.NeedsYou -> MaterialTheme.colorScheme.tertiary
        TaskStatus.Working, TaskStatus.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
    }

@Composable
private fun QuickActions(onQuickAction: (String) -> Unit) {
    val actions =
        listOf(
            stringResource(R.string.chat_quick_food),
            stringResource(R.string.chat_quick_bus),
            stringResource(R.string.chat_quick_cab),
        )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(actions) { action ->
            AssistChip(
                onClick = { onQuickAction(action) },
                label = { Text(action) },
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

@Composable
private fun InputBar(
    state: ChatUiState,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        OutlinedTextField(
            value = state.input,
            onValueChange = onInputChanged,
            placeholder = { Text(stringResource(R.string.chat_input_hint)) },
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            maxLines = 4,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onSend,
            enabled = state.canSend,
            modifier = Modifier.heightIn(min = 48.dp).padding(start = 8.dp),
        ) {
            Text(stringResource(R.string.chat_send))
        }
    }
}
