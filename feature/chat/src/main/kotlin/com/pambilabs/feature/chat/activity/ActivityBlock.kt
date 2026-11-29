package com.pambilabs.feature.chat.activity

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.SkipReason
import com.pambilabs.core.data.chat.StepAction
import com.pambilabs.core.data.chat.StepKind
import com.pambilabs.core.data.chat.TaskStep
import com.pambilabs.core.designsystem.PambiMark
import com.pambilabs.feature.chat.R

private val BlockShape = RoundedCornerShape(18.dp)
private val IconColumn = 24.dp
private val BlockPadding = 14.dp

/**
 * The block's one soft surface: a step off the chat canvas, with no border. The timeline's icons sit on the same
 * colour so they mask the line behind them.
 */
@Composable
internal fun blockColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

/** Green for "done" and for the picked place: readable on both themes. */
@Composable
internal fun successColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF5BD08F) else Color(0xFF1E7A47)

/**
 * A task's live activity: a header with where it is and for how long, the steps as a timeline (open while Pambi
 * works, shut to a one-line summary when it is done), and the places side by side when Pambi compared them.
 * [now] is read only by the running clock, so the rest does not redraw every second.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivityBlock(
    item: ChatItem.Activity,
    now: () -> Long,
    onToggle: (taskId: String, phase: ActivityPhase, expanded: Boolean) -> Unit,
    onOpenTask: (String) -> Unit,
    modifier: Modifier = Modifier,
    onStop: (taskId: String) -> Unit = {},
    onWatchLive: (taskId: String) -> Unit = {},
    liveOpening: Boolean = false,
    statusCheck: StatusCheck? = null,
    onWeeklyCheck: (GovReceipt) -> Unit = {},
) {
    val activity = item.activity
    Surface(
        shape = BlockShape,
        color = blockColor(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            ActivityHeader(
                activity = activity,
                expanded = item.expanded,
                now = now,
                onClick = { onToggle(activity.taskId, activity.phase, item.expanded) },
            )
            AnimatedVisibility(
                visible = item.expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    Timeline(activity)
                    if (item.ownerId != null && activity.phase.isOver) {
                        TextButton(
                            onClick = { onOpenTask(item.ownerId) },
                            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp).heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.activity_open_task)) }
                    }
                }
            }
            // The user is always in control: a running task can be stopped from the chat, even before Pambi has replied.
            // While Pambi works, the user can also watch its browser live (view only), in the app.
            if (!activity.phase.isOver) {
                FlowRow(modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                    TextButton(
                        onClick = { onStop(activity.taskId) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.activity_stop)) }
                    if (activity.phase == ActivityPhase.Working) {
                        TextButton(
                            onClick = { onWatchLive(activity.taskId) },
                            enabled = !liveOpening,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.activity_watch_live)) }
                    }
                }
            }
            if (activity.comparison.isNotEmpty()) {
                Comparison(
                    activity.comparison,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
                )
            }
            // The form stays in view while Pambi asks for what is missing; the receipt replaces it once filed.
            val receipt = activity.receipt
            if (receipt != null) {
                GovReceiptCard(
                    receipt = receipt,
                    statusCheck = statusCheck,
                    onWeeklyCheck = onWeeklyCheck,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                )
            } else {
                activity.form?.let {
                    GovFormCard(it, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun ActivityHeader(
    activity: TaskActivity,
    expanded: Boolean,
    now: () -> Long,
    onClick: () -> Unit,
) {
    val show = stringResource(R.string.activity_show_steps)
    val hide = stringResource(R.string.activity_hide_steps)
    val state = stringResource(if (expanded) R.string.activity_expanded else R.string.activity_collapsed)
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = if (expanded) hide else show, role = Role.Button, onClick = onClick)
                .semantics { stateDescription = state }
                .heightIn(min = 56.dp)
                .padding(horizontal = BlockPadding, vertical = 10.dp),
    ) {
        StatusBadge(activity.phase)
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            HeaderTitle(activity, now)
            val subtitle = headerSubtitle(activity, expanded)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp).size(22.dp).rotate(chevron),
        )
    }
}

/** "Pambi is working · 0:42": the only part that reads the clock. */
@Composable
private fun HeaderTitle(
    activity: TaskActivity,
    now: () -> Long,
) {
    val text =
        when (activity.phase) {
            ActivityPhase.Working -> {
                stringResource(R.string.activity_working_time, clockText(now() - activity.startedAtMillis))
            }

            ActivityPhase.NeedsYou -> {
                stringResource(R.string.activity_needs_you)
            }

            ActivityPhase.Done -> {
                val ended = activity.endedAtMillis
                if (ended != null && ended > activity.startedAtMillis) {
                    stringResource(R.string.activity_done_time, durationText(ended - activity.startedAtMillis))
                } else {
                    stringResource(R.string.activity_done)
                }
            }

            ActivityPhase.Failed -> {
                stringResource(R.string.activity_failed)
            }

            ActivityPhase.Stopped -> {
                stringResource(R.string.activity_stopped)
            }
        }
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color =
            when (activity.phase) {
                ActivityPhase.NeedsYou -> MaterialTheme.colorScheme.tertiary
                ActivityPhase.Failed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Shut, the current step while working, else the summary. Open while working, the timeline says it all. */
@Composable
private fun headerSubtitle(
    activity: TaskActivity,
    expanded: Boolean,
): String? {
    val current = activity.current
    if (!activity.phase.isOver && current != null) return if (expanded) summary(activity) else stepText(current)
    return summary(activity)
}

@Composable
private fun summary(activity: TaskActivity): String? {
    val steps =
        activity.stepCount
            .takeIf { it > 0 }
            ?.let { pluralStringResource(R.plurals.activity_steps, it, it) }
    val places =
        activity.places
            .takeIf { it > 1 }
            ?.let { pluralStringResource(R.plurals.activity_compared, it, it) }
    return when {
        places != null && steps != null -> stringResource(R.string.activity_summary_sep, places, steps)
        else -> places ?: steps ?: if (activity.phase.isOver) null else stringResource(R.string.activity_starting)
    }
}

@Composable
private fun StatusBadge(phase: ActivityPhase) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(32.dp)) {
        when (phase) {
            ActivityPhase.Working -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
                PambiMark(18.dp)
            }

            ActivityPhase.NeedsYou -> {
                Disc(
                    R.drawable.ic_step_wait,
                    MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.tertiary,
                )
            }

            ActivityPhase.Done -> {
                Disc(R.drawable.ic_check, successColor().copy(alpha = 0.16f), successColor())
            }

            ActivityPhase.Failed -> {
                Disc(R.drawable.ic_error, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error)
            }

            ActivityPhase.Stopped -> {
                Disc(
                    R.drawable.ic_step_skip,
                    MaterialTheme.colorScheme.surfaceContainerHighest,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Disc(
    icon: Int,
    background: Color,
    tint: Color,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(background),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** The steps, a thin line joining their icons. The step happening now is last and larger. */
@Composable
private fun Timeline(activity: TaskActivity) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = BlockPadding, end = BlockPadding, top = 2.dp, bottom = 8.dp)
                .drawBehind {
                    val x =
                        if (layoutDirection ==
                            LayoutDirection.Rtl
                        ) {
                            size.width - IconColumn.toPx() / 2
                        } else {
                            IconColumn.toPx() / 2
                        }
                    drawLine(line, Offset(x, 14.dp.toPx()), Offset(x, size.height - 14.dp.toPx()), 1.dp.toPx())
                },
    ) {
        activity.timeline.forEach { entry ->
            androidx.compose.runtime.key(entry.key) {
                when (entry) {
                    is TimelineEntry.Step -> StepRow(entry.step)
                    is TimelineEntry.Thoughts -> ThoughtsRow(entry)
                }
            }
        }
        val current = activity.current
        if (current != null) CurrentRow(current, activity.currentThought, activity.phase)
    }
}

@Composable
private fun StepRow(step: TaskStep) {
    val failed = step.kind == StepKind.Failed && step.reason != SkipReason.Cancelled
    val skipped = step.kind == StepKind.Skip
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .alpha(if (skipped) 0.6f else 1f)
                .semantics(mergeDescendants = true) {},
    ) {
        StepIcon(step)
        Text(
            text = stepText(step),
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (step.kind == StepKind.Decision) FontWeight.SemiBold else null,
            modifier = Modifier.weight(1f).padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
        )
    }
}

/**
 * Pambi's notes: muted, italic, behind a quote bar, never more than two lines. A run of notes one after another is
 * folded into its latest, since each one supersedes the last. TalkBack reads the whole note.
 */
@Composable
private fun ThoughtsRow(entry: TimelineEntry.Thoughts) {
    val label = stringResource(R.string.activity_thinking_label)
    val note = entry.notes.last()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .semantics(mergeDescendants = true) { contentDescription = "$label: $note" },
    ) {
        Disc(
            R.drawable.ic_step_thinking,
            blockColor(),
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            size = IconColumn,
            iconSize = 13.dp,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(start = 12.dp, top = 4.dp, bottom = 4.dp).height(IntrinsicSize.Min),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .width(2.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(1.dp)),
            )
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** The step happening now: larger, announced to TalkBack as it changes, with Pambi's latest note under it. */
@Composable
private fun CurrentRow(
    step: TaskStep,
    thought: String?,
    phase: ActivityPhase,
) {
    val waiting = phase == ActivityPhase.NeedsYou
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(IconColumn)
                    .clip(CircleShape)
                    .background(blockColor()),
        ) {
            if (waiting) {
                Icon(
                    painterResource(R.drawable.ic_step_wait),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = stepText(step),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (waiting) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (thought != null) {
                Text(
                    text = thought,
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** A brand initial for a step at a place; a small icon for the rest. */
@Composable
private fun StepIcon(step: TaskStep) {
    val site = step.site
    if (site != null && step.kind in setOf(StepKind.Open, StepKind.Option, StepKind.Skip)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(IconColumn)) {
            BrandAvatar(siteName(site), 22.dp)
        }
        return
    }
    if (step.kind == StepKind.Decision) {
        Disc(
            R.drawable.ic_check,
            successColor(),
            MaterialTheme.colorScheme.surface,
            size = IconColumn,
            iconSize = 15.dp,
        )
        return
    }
    val icon =
        when (step.kind) {
            StepKind.Plan -> {
                R.drawable.ic_step_plan
            }

            StepKind.Search -> {
                R.drawable.ic_step_search
            }

            StepKind.Action -> {
                if (step.action ==
                    StepAction.AddToCart
                ) {
                    R.drawable.ic_cart
                } else {
                    R.drawable.ic_step_action
                }
            }

            StepKind.Check -> {
                R.drawable.ic_step_check
            }

            StepKind.Wait -> {
                R.drawable.ic_step_wait
            }

            StepKind.Failed -> {
                R.drawable.ic_error
            }

            else -> {
                R.drawable.ic_step_globe
            }
        }
    Disc(
        icon,
        MaterialTheme.colorScheme.surfaceContainerHighest,
        if (step.kind ==
            StepKind.Failed
        ) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        size = IconColumn,
        iconSize = 14.dp,
    )
}

/** A place's initial on its brand colour, the same look as the Connections tab. */
@Composable
internal fun BrandAvatar(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    faded: Boolean = false,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .alpha(if (faded) 0.45f else 1f)
                .clip(CircleShape)
                .background(brandColor(name)),
    ) {
        // Sized to the circle, not the font scale: the initial is a logo, and must fit at 200%.
        val letter = with(LocalDensity.current) { (size * 0.46f).toSp() }
        Text(
            text = name.trim().take(1).uppercase(),
            fontSize = letter,
            lineHeight = letter,
            style =
                TextStyle(
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

private val BrandColors =
    mapOf(
        "zepto" to 0xFF5A1E96,
        "swiggy" to 0xFFFC8019,
        "zomato" to 0xFFE23744,
        "blinkit" to 0xFFE6A700,
        "bigbasket" to 0xFF84C225,
        "amazon" to 0xFF232F3E,
        "flipkart" to 0xFF2874F0,
        "redbus" to 0xFFD84E55,
        "irctc" to 0xFF1E3A8A,
        "ixigo" to 0xFFEC5B24,
        "makemytrip" to 0xFFE7282A,
        "uber" to 0xFF111111,
        "ola" to 0xFF2E7D32,
        "rapido" to 0xFFE5B800,
        "magicpin" to 0xFFD81B60,
        "tata 1mg" to 0xFFFF6F61,
        "pharmeasy" to 0xFF10847E,
        "bookmyshow" to 0xFFCC2D45,
        "jiomart" to 0xFF0078AD,
    )

private val Fallbacks = listOf(0xFF3F5E8C, 0xFF6B4F9B, 0xFF2D7D7A, 0xFF8C5A3C, 0xFF5B6B2E, 0xFF8C3F5E)

private fun brandColor(name: String): Color {
    val known = BrandColors[name.trim().lowercase()]
    return Color(known ?: Fallbacks[Math.floorMod(name.lowercase().hashCode(), Fallbacks.size)])
}
