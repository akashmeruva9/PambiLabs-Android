package com.pambilabs.feature.chat

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.chat.ChatAttachment
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.designsystem.PambiMark
import com.pambilabs.feature.chat.activity.ActivityBlock
import com.pambilabs.feature.chat.activity.ActivityPhase
import com.pambilabs.feature.chat.activity.ChatItem
import com.pambilabs.feature.chat.activity.Outcome
import com.pambilabs.feature.chat.activity.StatusCheck
import com.pambilabs.feature.chat.activity.successColor

/** What the list's rows can ask the screen to do. */
internal class MessageActions(
    val onRetry: (String) -> Unit,
    val onOpenTask: (String) -> Unit,
    val onOpenLink: (MessageLink) -> Unit,
    val onQuickReply: (String) -> Unit,
    val onToggleActivity: (taskId: String, phase: ActivityPhase, expanded: Boolean) -> Unit,
    val onStopTask: (taskId: String) -> Unit = {},
    val onWeeklyCheck: (GovReceipt) -> Unit = {},
    val onWatchLive: (taskId: String) -> Unit = {},
)

@Composable
internal fun MessageList(
    items: List<ChatItem>,
    listState: LazyListState,
    now: () -> Long,
    actions: MessageActions,
    modifier: Modifier = Modifier,
    statusChecks: Map<String, StatusCheck> = emptyMap(),
    /** The task whose live view is being fetched: its Watch live button waits. */
    liveOpening: String? = null,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(items, key = { it.key }, contentType = { it::class }) { item ->
            when (item) {
                is ChatItem.User -> {
                    UserMessage(item, actions.onRetry)
                }

                is ChatItem.Pambi -> {
                    PambiMessage(item, actions)
                }

                is ChatItem.Helper -> {
                    HelperMessage(item)
                }

                is ChatItem.Activity -> {
                    ActivityBlock(
                        item,
                        now,
                        actions.onToggleActivity,
                        actions.onOpenTask,
                        onStop = actions.onStopTask,
                        onWatchLive = actions.onWatchLive,
                        liveOpening = liveOpening == item.activity.taskId,
                        statusCheck = item.activity.receipt?.let { statusChecks[it.reference] },
                        onWeeklyCheck = actions.onWeeklyCheck,
                    )
                }

                is ChatItem.Time -> {
                    TimeLabel(item.atMillis)
                }

                ChatItem.Typing -> {
                    Typing()
                }
            }
        }
    }
}

@Composable
private fun TimeLabel(atMillis: Long) {
    val context = LocalContext.current
    val flags =
        if (DateUtils.isToday(atMillis)) {
            DateUtils.FORMAT_SHOW_TIME
        } else {
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
        }
    Text(
        text = DateUtils.formatDateTime(context, atMillis, flags),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    )
}

/** The user's words: a bubble on the end side. A tap or long-press shows when it was sent. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserMessage(
    item: ChatItem.User,
    onRetry: (String) -> Unit,
) {
    var showTime by rememberSaveable(item.id) { mutableStateOf(false) }
    val label = stringResource(R.string.chat_show_time)
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier =
                Modifier
                    .padding(start = 48.dp)
                    .widthIn(max = 320.dp)
                    .combinedClickable(
                        onClickLabel = label,
                        onLongClickLabel = label,
                        onLongClick = { showTime = !showTime },
                        onClick = { showTime = !showTime },
                    ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
                item.attachments.forEach { AttachedRow(it) }
                if (item.text.isNotBlank() || item.attachments.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.spoken) {
                            Icon(
                                painterResource(R.drawable.ic_mic),
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp).size(16.dp).alpha(0.7f),
                            )
                        }
                        Text(text = item.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        AnimatedVisibility(visible = showTime) {
            val context = LocalContext.current
            Text(
                text =
                    stringResource(
                        R.string.chat_sent_at,
                        DateUtils.formatDateTime(context, item.atMillis, DateUtils.FORMAT_SHOW_TIME),
                    ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, end = 4.dp),
            )
        }
        SendStateLabel(item, onRetry)
    }
}

/** A document sent with the message: its icon and name, read out as "Attached document: bill.pdf". */
@Composable
private fun AttachedRow(attachment: ChatAttachment) {
    val name = attachment.name.ifBlank { stringResource(R.string.chat_attach_unnamed) }
    val description = stringResource(R.string.chat_attach_on_message, name)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .padding(bottom = 6.dp)
                .clearAndSetSemantics { contentDescription = description },
    ) {
        Icon(
            painterResource(attachmentIcon(attachment.mimeType)),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun SendStateLabel(
    item: ChatItem.User,
    onRetry: (String) -> Unit,
) {
    when (item.sendState) {
        SendState.Pending -> {
            Text(
                text = stringResource(R.string.chat_state_waiting),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp, end = 4.dp),
            )
        }

        SendState.Failed -> {
            TextButton(onClick = { onRetry(item.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(text = stringResource(R.string.chat_state_failed_retry), color = MaterialTheme.colorScheme.error)
            }
        }

        SendState.Sending, SendState.Sent -> {
            Unit
        }
    }
}

/**
 * A family helper's reply: a bubble on the start side, labelled "From Riya", so it is never mistaken for Pambi's
 * words. It is shown as written and is never sent to the model.
 */
@Composable
private fun HelperMessage(item: ChatItem.Helper) {
    val label =
        if (item.name.isBlank()) {
            stringResource(R.string.chat_from_family)
        } else {
            stringResource(R.string.chat_from_helper, item.name)
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {},
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(end = 48.dp).widthIn(max = 320.dp),
        ) {
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            )
        }
    }
}

/** Pambi's words: full width on the page, as in a good assistant, then whatever the user can do next. */
@Composable
private fun PambiMessage(
    item: ChatItem.Pambi,
    actions: MessageActions,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (item.showMark) PambiByline()
        if (item.text.isNotBlank()) MarkdownText(item.text)
        item.outcome?.let { OutcomeRow(it, item.offerReplies, actions) }
        item.link?.let { LinkCard(it, if (item.offerReplies) actions.onQuickReply else null, actions.onOpenLink) }
        val outcome = item.outcome
        if (outcome?.needsApproval == true && item.link == null && outcome.ownerId != null) {
            ApprovalCard(onReview = { actions.onOpenTask(outcome.ownerId) })
        }
        item.legacyTask?.let { LegacyTaskRow(it) { actions.onOpenTask(item.id) } }
    }
}

@Composable
private fun PambiByline() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PambiMark(22.dp)
        Text(
            text = stringResource(R.string.chat_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** How the task ended, as a small chip; after a failure, the next step is one tap. */
@Composable
private fun OutcomeRow(
    outcome: Outcome,
    offerRetry: Boolean,
    actions: MessageActions,
) {
    val (label, icon, color) =
        when (outcome.phase) {
            ActivityPhase.Done -> {
                Triple(R.string.outcome_done, R.drawable.ic_check_circle, successColor())
            }

            ActivityPhase.NeedsYou -> {
                Triple(
                    R.string.outcome_needs_you,
                    R.drawable.ic_step_wait,
                    MaterialTheme.colorScheme.tertiary,
                )
            }

            ActivityPhase.Failed -> {
                Triple(
                    R.string.outcome_failed,
                    R.drawable.ic_error,
                    MaterialTheme.colorScheme.error,
                )
            }

            ActivityPhase.Stopped -> {
                Triple(
                    R.string.outcome_stopped,
                    R.drawable.ic_step_skip,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ActivityPhase.Working -> {
                return
            }
        }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = CircleShape,
            color = color.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            ) {
                Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = color,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        val retry = outcome.retryText
        if (outcome.phase == ActivityPhase.Failed && offerRetry && retry != null) {
            OutlinedButton(onClick = { actions.onQuickReply(retry) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.outcome_try_again))
            }
        }
    }
}

/**
 * Pambi is waiting for the user to approve: the button opens the full approval screen, where the quote is built
 * from the backend's structured data and approving needs a fingerprint (project rules, section 1A).
 */
@Composable
private fun ApprovalCard(onReview: () -> Unit) {
    ActionCard(
        icon = R.drawable.ic_lock,
        accent = MaterialTheme.colorScheme.tertiary,
        title = stringResource(R.string.approval_card_title),
        body = stringResource(R.string.approval_card_body),
        button = stringResource(R.string.approval_card_button),
        onClick = onReview,
    )
}

/**
 * The link under a message, as a card that says where it goes: the merchant's app on the cart Pambi filled, the
 * in-app review of the final page, or the secure page. For a cart in the merchant's app, the newest message also
 * offers the two answers Pambi is waiting for.
 */
@Composable
private fun LinkCard(
    link: MessageLink,
    onQuickReply: ((String) -> Unit)?,
    onOpenLink: (MessageLink) -> Unit,
) {
    val (icon, title, body) =
        when (link.kind) {
            LinkKind.MerchantApp -> {
                Triple(R.drawable.ic_cart, R.string.link_card_app_title, R.string.link_card_app_body)
            }

            LinkKind.SecurePage -> {
                Triple(R.drawable.ic_lock, R.string.link_card_secure_title, R.string.link_card_secure_body)
            }

            LinkKind.Review -> {
                Triple(R.drawable.ic_step_check, R.string.link_card_review_title, R.string.link_card_review_body)
            }

            LinkKind.Other -> {
                Triple(R.drawable.ic_open_external, R.string.link_card_other_title, null)
            }
        }
    val button =
        link.label.ifBlank {
            stringResource(if (link.kind == LinkKind.Review) R.string.review_button else R.string.chat_link_open)
        }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionCard(
            icon = icon,
            accent = MaterialTheme.colorScheme.tertiary,
            title = stringResource(title),
            body = body?.let { stringResource(it) },
            button = button,
            onClick = { onOpenLink(link) },
        )
        if (link.kind == LinkKind.MerchantApp && onQuickReply != null) {
            val paid = stringResource(R.string.chat_handoff_paid)
            val notBuying = stringResource(R.string.chat_handoff_not_buying)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

@Suppress("LongParameterList")
@Composable
private fun ActionCard(
    icon: Int,
    accent: Color,
    title: String,
    body: String?,
    button: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(36.dp).background(accent.copy(alpha = 0.14f), CircleShape),
                ) {
                    Icon(
                        painterResource(icon),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (body != null) {
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
            Button(
                onClick = onClick,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(button, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A task card from before tasks had steps: its title and state in one row; it opens the task screen. */
@Composable
private fun LegacyTaskRow(
    task: TaskCard,
    onClick: () -> Unit,
) {
    val color =
        when (task.status) {
            TaskStatus.Done -> successColor()
            TaskStatus.Failed -> MaterialTheme.colorScheme.error
            TaskStatus.NeedsYou -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val status =
        stringResource(
            when (task.status) {
                TaskStatus.NeedsYou -> R.string.chat_task_needs_you
                TaskStatus.Done -> R.string.chat_task_done
                TaskStatus.Failed -> R.string.chat_task_failed
                TaskStatus.Cancelled -> R.string.chat_task_cancelled
                TaskStatus.Working, TaskStatus.Unknown -> R.string.chat_task_working
            },
        )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Box(modifier = Modifier.size(8.dp).background(color, CircleShape))
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Text(
                text = status,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Pambi has been asked: the mark and softly pulsing dots. Announced once to a screen reader. */
@Composable
internal fun Typing(modifier: Modifier = Modifier) {
    val working = stringResource(R.string.chat_typing)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .semantics {
                    contentDescription = working
                    liveRegion = LiveRegionMode.Polite
                },
    ) {
        PambiMark(22.dp)
        Text(
            text = working,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp),
        ) {
            val transition = rememberInfiniteTransition(label = "typing")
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
                            .size(5.dp)
                            .alpha(alpha)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                )
            }
        }
    }
}

private const val DOTS = 3
