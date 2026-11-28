package com.pambilabs.feature.bubble.live

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pambilabs.core.data.screen.CautionKind
import com.pambilabs.core.data.screen.ScamAction
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.data.screen.ScamVerdict
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenAnswer
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ui.BubbleIcons
import com.pambilabs.feature.bubble.ui.MOTION_MEDIUM
import com.pambilabs.feature.bubble.ui.MOTION_SHORT
import com.pambilabs.feature.bubble.ui.ShimmerLines
import com.pambilabs.feature.bubble.ui.Tone
import com.pambilabs.feature.bubble.ui.toneColors

/** What the live card can ask for. Every default does nothing, so previews and tests can leave any out. */
data class LiveCardActions(
    val onTalk: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onTuckAway: () -> Unit = {},
    val onQuick: (ScreenAction) -> Unit = {},
    val onShowMe: () -> Unit = {},
    val onDoForMe: () -> Unit = {},
    val onReplay: () -> Unit = {},
    val onStopSpeaking: () -> Unit = {},
    val onToggleExpanded: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onScamAction: (ScamAction) -> Unit = {},
)

/**
 * The small card beside the bubble while the screen is shared. The user's app stays in view and usable around it:
 * the card is at most 300dp wide and only as tall as what it says. One line of state on top (listening, looking,
 * the answer), and the bubble's menu as chips below it.
 */
@Composable
fun LiveCard(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
    maxHeight: Dp = Dp.Unspecified,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        tonalElevation = 2.dp,
        modifier = modifier.widthIn(min = MIN_WIDTH.dp, max = MAX_WIDTH.dp).heightIn(max = maxHeight),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .animateContentSize(tween(MOTION_MEDIUM))
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
        ) {
            Header(actions)
            Column(Modifier.padding(end = 12.dp)) {
                AnimatedContent(
                    targetState = state.phase,
                    transitionSpec = { fadeIn(tween(MOTION_MEDIUM)) togetherWith fadeOut(tween(MOTION_SHORT)) },
                    label = "phase",
                ) { phase ->
                    when (phase) {
                        LivePhase.Ready -> Ready(actions)
                        LivePhase.Listening -> Listening(state)
                        LivePhase.Looking -> Looking(state.action)
                        LivePhase.Answer -> state.answer?.let { Answer(state, it, actions) }
                        LivePhase.Problem -> Problem(state.problem ?: LiveProblem.Unknown, actions)
                    }
                }
                Menu(state, actions, Modifier.padding(top = 12.dp))
            }
        }
    }
}

private const val MIN_WIDTH = 248
private const val MAX_WIDTH = 300

/** "● Sharing screen", then Stop and Hide. The dot is the one accent: it means the share is live. */
@Composable
private fun Header(actions: LiveCardActions) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        LiveDot()
        Text(
            stringResource(R.string.live_sharing),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        val stopLabel = stringResource(R.string.live_stop_sharing)
        // Quiet: the live dot is the one accent here. Stopping is easy to find, not shouted.
        TextButton(
            onClick = actions.onStop,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = stopLabel },
        ) {
            Icon(BubbleIcons.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.live_stop), modifier = Modifier.padding(start = 6.dp))
        }
        IconButton(onClick = actions.onTuckAway, modifier = Modifier.size(48.dp)) {
            Icon(
                BubbleIcons.Minimise,
                contentDescription = stringResource(R.string.live_tuck_away),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun LiveDot() {
    val t = rememberInfiniteTransition(label = "live")
    val glow by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse),
        label = "glow",
    )
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(14.dp)) {
        Box(
            Modifier
                .size(14.dp)
                .alpha(glow * HALO_ALPHA)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    }
}

private const val PULSE_MILLIS = 900
private const val HALO_ALPHA = 0.35f

@Composable
private fun Statement(
    @StringRes text: Int,
    modifier: Modifier = Modifier,
) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        modifier =
            modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
    )
}

@Composable
private fun Hint(
    @StringRes text: Int,
    modifier: Modifier = Modifier,
) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

// --- the states ---

@Composable
private fun Ready(actions: LiveCardActions) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Statement(R.string.live_ready)
            Hint(R.string.live_ready_hint, Modifier.padding(top = 4.dp))
        }
        val talk = stringResource(R.string.live_talk)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .padding(start = 12.dp)
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(role = Role.Button, onClick = actions.onTalk)
                    .semantics { contentDescription = talk },
        ) {
            Icon(
                BubbleIcons.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun Listening(state: LiveUiState) {
    Column(Modifier.padding(top = 4.dp)) {
        val answer = state.answer
        if (state.followUp && answer != null) {
            Text(
                answer.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            LevelBars(state.level)
            Statement(
                if (state.followUp) R.string.live_follow_up else R.string.live_listening,
                Modifier.padding(start = 12.dp),
            )
        }
        Hint(R.string.live_listening_hint, Modifier.padding(top = 4.dp))
    }
}

/** Five bars that move with the voice, so the user sees Pambi hears them. */
@Composable
private fun LevelBars(level: Float) {
    val t = rememberInfiniteTransition(label = "bars")
    val idle by t.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse),
        label = "idle",
    )
    val loud by animateFloatAsState(level, tween(MOTION_SHORT), label = "level")
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(28.dp),
    ) {
        BAR_SHAPE.forEach { k ->
            val h = (idle + loud * k).coerceIn(0.15f, 1f)
            Box(
                Modifier
                    .width(4.dp)
                    .height((28 * h).dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

private val BAR_SHAPE = listOf(0.5f, 0.85f, 1f, 0.75f, 0.45f)

@Composable
private fun Looking(action: ScreenAction?) {
    Column(Modifier.padding(top = 4.dp)) {
        Statement(
            when (action) {
                ScreenAction.ScamCheck -> R.string.ask_thinking_scam
                ScreenAction.Translate -> R.string.ask_thinking_translate
                else -> R.string.ask_thinking
            },
        )
        ShimmerLines(Modifier.fillMaxWidth().padding(top = 12.dp), lines = 2)
    }
}

@Composable
private fun Answer(
    state: LiveUiState,
    answer: ScreenAnswer,
    actions: LiveCardActions,
) {
    Column(Modifier.padding(top = 4.dp)) {
        answer.heard?.takeIf { it.isNotBlank() }?.let {
            Text(
                stringResource(R.string.ask_quote, it),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        answer.scam?.let { Verdict(it.verdict, Modifier.padding(bottom = 6.dp)) }
        Row(verticalAlignment = Alignment.Top) {
            val shown = stringResource(R.string.ask_section_shown)
            val hidden = stringResource(R.string.ask_section_hidden)
            Text(
                answer.text,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                maxLines = if (state.expanded) Int.MAX_VALUE else ANSWER_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = actions.onToggleExpanded)
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            stateDescription = if (state.expanded) shown else hidden
                        },
            )
            if (state.canReplay) {
                IconButton(
                    onClick = if (state.speaking) actions.onStopSpeaking else actions.onReplay,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Icon(
                            if (state.speaking) BubbleIcons.Stop else BubbleIcons.Speaker,
                            contentDescription =
                                stringResource(if (state.speaking) R.string.ask_stop_speaking else R.string.ask_replay),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        answer.caution?.takeIf { it.kind != CautionKind.Other || it.say.isNotBlank() }?.let { c ->
            val tone = toneColors(Tone.Caution)
            Row(
                verticalAlignment = Alignment.Top,
                modifier =
                    Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tone.surface)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .semantics(mergeDescendants = true) {},
            ) {
                Icon(
                    BubbleIcons.Warning,
                    contentDescription = null,
                    tint = tone.content,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    c.say,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (state.expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

private const val ANSWER_LINES = 3

/** The scam verdict as one tinted word with its icon: red, amber, or neutral (there is no "safe"). */
@Composable
private fun Verdict(
    verdict: ScamVerdict,
    modifier: Modifier = Modifier,
) {
    val (title, tone, icon) =
        when (verdict) {
            ScamVerdict.LikelyScam -> Triple(R.string.ask_scam_likely, Tone.Danger, BubbleIcons.Shield)
            ScamVerdict.Suspicious -> Triple(R.string.ask_scam_suspicious, Tone.Caution, BubbleIcons.Warning)
            ScamVerdict.NoSigns -> Triple(R.string.ask_scam_no_signs, Tone.Neutral, BubbleIcons.ShieldCheck)
        }
    val c = toneColors(tone)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .clip(CircleShape)
                .background(c.surface)
                .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.content, modifier = Modifier.size(18.dp))
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = c.content,
            modifier = Modifier.padding(start = 6.dp).semantics { heading() },
        )
    }
}

@Composable
private fun Problem(
    problem: LiveProblem,
    actions: LiveCardActions,
) {
    val words =
        when (problem) {
            LiveProblem.Network -> R.string.ask_error_network
            LiveProblem.NotHeard -> R.string.ask_error_not_heard
            LiveProblem.TooLarge -> R.string.ask_error_too_large
            LiveProblem.RateLimited -> R.string.ask_error_rate
            LiveProblem.ConsentNeeded -> R.string.ask_error_consent
            LiveProblem.SignedOut -> R.string.ask_error_signed_out
            LiveProblem.Unavailable -> R.string.ask_error_unavailable
            LiveProblem.MicBusy -> R.string.live_error_mic_busy
            LiveProblem.MicOff -> R.string.live_error_mic_off
            LiveProblem.Secure -> R.string.live_error_secure
            LiveProblem.CaptureFailed -> R.string.live_error_capture
            LiveProblem.Unknown -> R.string.ask_error_unknown
        }
    val retry =
        problem in
            setOf(
                LiveProblem.Network,
                LiveProblem.NotHeard,
                LiveProblem.TooLarge,
                LiveProblem.RateLimited,
                LiveProblem.Unavailable,
                LiveProblem.MicBusy,
                LiveProblem.CaptureFailed,
                LiveProblem.Unknown,
            )
    val icon =
        when (problem) {
            LiveProblem.Network -> BubbleIcons.CloudOff
            LiveProblem.Secure -> BubbleIcons.Lock
            else -> BubbleIcons.Info
        }
    Column(Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp).size(20.dp),
            )
            Text(
                stringResource(words),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (retry) {
            TextButton(onClick = actions.onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.ask_try_again))
            }
        }
    }
}

// --- the menu ---

/**
 * The bubble's menu as chips: "Show me" is the one filled button when there are steps (and "Call 1930" when a
 * scam is likely); the rest are quiet chips that wrap onto a second line.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Menu(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
) {
    val answer = state.answer.takeIf { state.phase == LivePhase.Answer }
    val busy = state.phase == LivePhase.Looking
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (answer != null && answer.steps.isNotEmpty()) {
            Button(
                onClick = actions.onShowMe,
                shape = CircleShape,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.heightIn(min = 48.dp).padding(vertical = 4.dp),
            ) {
                Icon(BubbleIcons.Touch, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.ask_show_me), modifier = Modifier.padding(start = 8.dp))
            }
        }
        val scam = answer?.scam
        scam?.actions?.filter { it.target != null }?.forEach { a ->
            val danger = a.kind == ScamActionKind.Call && scam.verdict == ScamVerdict.LikelyScam
            Chip(
                icon = if (a.kind == ScamActionKind.Call) BubbleIcons.Phone else BubbleIcons.OpenLink,
                label = a.label,
                tone = if (danger) Tone.Danger else Tone.Neutral,
                onClick = { actions.onScamAction(a) },
            )
        }
        Chip(BubbleIcons.Info, stringResource(R.string.ask_action_explain), enabled = !busy) {
            actions.onQuick(ScreenAction.Explain)
        }
        Chip(BubbleIcons.Translate, stringResource(R.string.ask_action_translate), enabled = !busy) {
            actions.onQuick(ScreenAction.Translate)
        }
        Chip(BubbleIcons.Shield, stringResource(R.string.ask_action_scam), enabled = !busy) {
            actions.onQuick(ScreenAction.ScamCheck)
        }
        if (answer?.suggestedGoal?.isNotBlank() == true) {
            Chip(BubbleIcons.Sparkle, stringResource(R.string.ask_action_do), onClick = actions.onDoForMe)
        }
    }
}

@Composable
private fun Chip(
    icon: ImageVector,
    label: String,
    tone: Tone = Tone.Neutral,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = toneColors(tone)
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(label, maxLines = 1) },
        leadingIcon = {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize),
                tint = if (tone == Tone.Neutral) MaterialTheme.colorScheme.onSurfaceVariant else c.content,
            )
        },
        shape = CircleShape,
        colors =
            if (tone == Tone.Neutral) {
                AssistChipDefaults.assistChipColors()
            } else {
                AssistChipDefaults.assistChipColors(containerColor = c.surface, labelColor = c.content)
            },
        border = if (tone == Tone.Neutral) AssistChipDefaults.assistChipBorder(enabled) else null,
    )
}
