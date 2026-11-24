package com.pambilabs.feature.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus

private const val VOICE_MARK = "🎤"

/** The backend shows back what it heard of a spoken message as "🎤 what was said". It is the user's own words. */
internal fun ChatMessage.isVoiceEcho(): Boolean = sender == Sender.Pambi && text.startsWith(VOICE_MARK)

internal fun ChatMessage.spokenText(): String = text.removePrefix(VOICE_MARK).trim()

/**
 * True when Pambi has been told and has not answered yet. A message still waiting to be sent (or failed) is not "being
 * worked on", so the dots would be a lie: it shows its own "waiting" or "retry" label instead.
 */
internal fun List<ChatMessage>.isAwaitingReply(): Boolean {
    val last = lastOrNull() ?: return false
    return last.isVoiceEcho() || (last.sender == Sender.User && last.sendState == SendState.Sent)
}

@Composable
internal fun MessageList(
    messages: List<ChatMessage>,
    isThinking: Boolean,
    onRetry: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenLink: (MessageLink) -> Unit = {},
    onQuickReply: (String) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val lastIndex = messages.lastIndex + if (isThinking) 1 else 0
    // Newest is at the bottom: keep it in view when something arrives.
    LaunchedEffect(messages.size, isThinking) {
        if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(messages.size, key = { messages[it].id }) { index ->
            val message = messages[index]
            val previous = messages.getOrNull(index - 1)
            MessageItem(
                message = message,
                // The mark goes on the first message of a run from Pambi, not on every one.
                showMark =
                    message.sender == Sender.Pambi && !message.isVoiceEcho() &&
                        (previous == null || previous.sender != Sender.Pambi || previous.isVoiceEcho()),
                onRetry = onRetry,
                onOpenTask = onOpenTask,
                onOpenLink = onOpenLink,
                // Replies are offered only on the newest message: an old card must not answer a newer question.
                onQuickReply = if (index == messages.lastIndex) onQuickReply else null,
            )
        }
        if (isThinking) item(key = "thinking") { Thinking() }
    }
}

/** The small round "P" that says a message is from Pambi. */
@Composable
internal fun PambiMark(
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).background(MaterialTheme.colorScheme.primary, CircleShape),
    ) {
        Text(
            text = "P",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun MessageItem(
    message: ChatMessage,
    showMark: Boolean,
    onRetry: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenLink: (MessageLink) -> Unit,
    onQuickReply: ((String) -> Unit)?,
) {
    val fromUser = message.sender == Sender.User || message.isVoiceEcho()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start,
    ) {
        if (fromUser) {
            UserBubble(
                if (message.isVoiceEcho()) message.spokenText() else message.text,
                spoken = message.isVoiceEcho(),
            )
        } else {
            PambiText(message.text, showMark)
        }
        if (!fromUser) {
            message.link?.let { LinkActions(it, onOpenLink, onQuickReply) }
        }
        message.task?.let {
            TaskCardView(it, onClick = { onOpenTask(message.id) }, modifier = Modifier.padding(top = 10.dp))
        }
        if (message.sender == Sender.User) SendStateLabel(message, onRetry)
    }
}

/**
 * The button under a message that opens the merchant's app (on the cart Pambi filled) or the secure page. For a cart
 * handed to the merchant's app, the newest message also offers the two answers Pambi is waiting for.
 */
@Composable
private fun LinkActions(
    link: MessageLink,
    onOpenLink: (MessageLink) -> Unit,
    onQuickReply: ((String) -> Unit)?,
) {
    Column(modifier = Modifier.padding(start = 36.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = { onOpenLink(link) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                link.label.ifBlank {
                    stringResource(
                        if (link.kind ==
                            LinkKind.Review
                        ) {
                            R.string.review_button
                        } else {
                            R.string.chat_link_open
                        },
                    )
                },
            )
        }
        if (link.kind == LinkKind.MerchantApp && onQuickReply != null) {
            val paid = stringResource(R.string.chat_handoff_paid)
            val notBuying = stringResource(R.string.chat_handoff_not_buying)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onQuickReply(paid) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(paid)
                }
                TextButton(onClick = { onQuickReply(notBuying) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(notBuying)
                }
            }
        }
    }
}

/** The user's words: a cream bubble on the dark theme (the website's "bone"), right-aligned. */
@Composable
private fun UserBubble(
    text: String,
    spoken: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.widthIn(max = 300.dp),
    ) {
        Text(
            text = if (spoken) "$VOICE_MARK  $text" else text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
        )
    }
}

/** Pambi's words: plain text on the page, as in a good assistant, with the mark at the start of a run. */
@Composable
private fun PambiText(
    text: String,
    showMark: Boolean,
) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.size(28.dp)) { if (showMark) PambiMark(28.dp) }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 12.dp, top = 3.dp).weight(1f),
        )
    }
}

@Composable
private fun SendStateLabel(
    message: ChatMessage,
    onRetry: (String) -> Unit,
) {
    when (message.sendState) {
        SendState.Pending -> {
            Text(
                text = stringResource(R.string.chat_state_waiting),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp, end = 4.dp),
            )
        }

        SendState.Failed -> {
            TextButton(onClick = { onRetry(message.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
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

/** Three softly pulsing dots: Pambi is on it. Announced once to a screen reader. */
@Composable
internal fun Thinking(modifier: Modifier = Modifier) {
    val working = stringResource(R.string.chat_thinking)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = working
                    liveRegion = LiveRegionMode.Polite
                },
    ) {
        Box(modifier = Modifier.size(28.dp)) { PambiMark(28.dp) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp),
        ) {
            val transition = rememberInfiniteTransition(label = "thinking")
            repeat(DOTS) { i ->
                val alpha by transition.animateFloat(
                    initialValue = 0.2f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 560, delayMillis = i * 160, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "dot$i",
                )
                Box(
                    modifier =
                        Modifier
                            .size(7.dp)
                            .alpha(alpha)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                )
            }
        }
    }
}

private const val DOTS = 3

/** A task as a card: a stripe in the colour of its state, the title, a state tag and the current step. */
@Composable
private fun TaskCardView(
    task: TaskCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = task.status.accent()
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        // Flat with a hairline border: shadows do not show on a dark background.
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(start = 40.dp).heightIn(min = 56.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(task.status.labelRes()).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
                if (task.currentStep != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (task.status == TaskStatus.Working) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = accent,
                            )
                        }
                        // TalkBack announces each new step without the user having to look for it.
                        Text(
                            text = task.currentStep!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier =
                                Modifier
                                    .padding(start = if (task.status == TaskStatus.Working) 10.dp else 0.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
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
private fun TaskStatus.accent(): Color =
    when (this) {
        TaskStatus.Done -> MaterialTheme.colorScheme.onSurface
        TaskStatus.Failed -> MaterialTheme.colorScheme.error
        TaskStatus.Cancelled -> MaterialTheme.colorScheme.outline
        TaskStatus.NeedsYou -> MaterialTheme.colorScheme.tertiary
        TaskStatus.Working, TaskStatus.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
    }
