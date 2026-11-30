package com.pambilabs.feature.bubble.live

import android.view.accessibility.AccessibilityManager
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.pambilabs.core.data.screen.OpenApp
import com.pambilabs.core.data.screen.ScamAction
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.data.screen.ScamVerdict
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenAnswer
import com.pambilabs.feature.bubble.R
import com.pambilabs.feature.bubble.ui.BubbleIcons
import com.pambilabs.feature.bubble.ui.MOTION_MEDIUM
import com.pambilabs.feature.bubble.ui.MOTION_SHORT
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
    val onToggleWords: () -> Unit = {},
    val onOpenApp: (OpenApp) -> Unit = {},
    val onCloseMenu: () -> Unit = {},
    val onMinimise: () -> Unit = {},
    /** The Stop beside the bubble: stop listening, looking or speaking, and end the screen share. */
    val onStopVoice: () -> Unit = {},
    val onOpenConversation: () -> Unit = {},
    val onCloseConversation: () -> Unit = {},
    /** Opens, in the app, what waits for the user's OK. The OK itself is given there, never here (rules §1A). */
    val onOpenNeedsYou: () -> Unit = {},
    /** Opens the app's "Report it with Pambi" on this scam check; the user confirms the report there. */
    val onReportScam: (String) -> Unit = {},
)

/**
 * The small card beside the bubble while the screen is shared. Voice first: Pambi speaks its answers, so the card
 * shows only what is happening (listening, looking, speaking) and at most one thing to do next (Show me, or Call
 * 1930 when a scam is likely). Everything else is behind More, and voice covers it anyway ("explain this", "is this
 * a scam?"). The answer's words show only when the user turned words on, TalkBack is on, or no voice came.
 *
 * Solid surfaces only: it sits over another app, so nothing in it is see-through.
 */
@Composable
fun LiveCard(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
    maxHeight: Dp = Dp.Unspecified,
    screenReaderOn: Boolean = rememberScreenReaderOn(),
    startWithMoreOpen: Boolean = false,
) {
    var moreOpen by rememberSaveable { mutableStateOf(startWithMoreOpen) }
    val words = state.showWords || state.voiceFailed || screenReaderOn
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
            Header(actions, moreOpen) { moreOpen = !moreOpen }
            Column(Modifier.padding(end = 12.dp)) {
                AnimatedContent(
                    targetState = state.phase,
                    transitionSpec = { fadeIn(tween(MOTION_MEDIUM)) togetherWith fadeOut(tween(MOTION_SHORT)) },
                    label = "phase",
                ) { phase ->
                    when (phase) {
                        LivePhase.Ready -> Ready(actions)
                        LivePhase.Listening -> Listening(state, words, actions)
                        LivePhase.Looking -> Looking(state.action)
                        LivePhase.Answer -> state.answer?.let { Answer(state, it, actions, words) }
                        LivePhase.Problem -> Problem(state.problem ?: LiveProblem.Unknown, actions)
                    }
                }
                NextAction(state, actions, Modifier.padding(top = 12.dp))
                if (moreOpen) {
                    More(state, actions, Modifier.padding(top = 8.dp)) { moreOpen = false }
                }
            }
        }
    }
}

private const val MIN_WIDTH = 248
private const val MAX_WIDTH = 300

/** "● Sharing", then More and Stop. The dot is the one accent: it means the share is live. */
@Composable
private fun Header(
    actions: LiveCardActions,
    moreOpen: Boolean,
    onMore: () -> Unit,
) {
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
        val moreLabel = stringResource(if (moreOpen) R.string.live_less else R.string.live_more)
        IconButton(
            onClick = onMore,
            modifier = Modifier.size(48.dp).semantics { stateDescription = moreLabel },
        ) {
            Icon(
                if (moreOpen) BubbleIcons.ChevronDown else BubbleIcons.More,
                contentDescription = stringResource(R.string.live_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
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
    }
}

/** True while TalkBack (or another touch-exploring screen reader) is on: the answer's words then always show. */
@Composable
fun rememberScreenReaderOn(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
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

// --- the states ---

@Composable
private fun Ready(actions: LiveCardActions) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Statement(R.string.live_ready)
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
private fun Listening(
    state: LiveUiState,
    words: Boolean,
    actions: LiveCardActions,
) {
    Column(Modifier.padding(top = 4.dp)) {
        val answer = state.answer
        if (words && state.followUp && answer != null) {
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
                Modifier.weight(1f).padding(start = 12.dp),
            )
            FilledTonalIconButton(onClick = actions.onStopVoice, modifier = Modifier.size(48.dp)) {
                Icon(
                    BubbleIcons.Stop,
                    contentDescription = stringResource(R.string.live_stop_listening),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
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
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        LookingEye()
        Statement(
            modifier = Modifier.padding(start = 12.dp),
            text =
                when (action) {
                    ScreenAction.ScamCheck -> R.string.ask_thinking_scam
                    ScreenAction.Translate -> R.string.ask_thinking_translate
                    else -> R.string.ask_thinking
                },
        )
    }
}

/** An eye in a soft solid circle that gently breathes while Pambi looks at the screen. */
@Composable
private fun LookingEye() {
    val t = rememberInfiniteTransition(label = "look")
    val k by t.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse),
        label = "breath",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Icon(
            BubbleIcons.Eye,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp).alpha(k),
        )
    }
}

@Composable
private fun Answer(
    state: LiveUiState,
    answer: ScreenAnswer,
    actions: LiveCardActions,
    words: Boolean,
) {
    Column(Modifier.padding(top = 4.dp)) {
        answer.scam?.let { Verdict(it.verdict, Modifier.padding(bottom = 8.dp)) }
        Voice(state, actions)
        if (words) {
            Words(state, answer, actions, Modifier.padding(top = 8.dp))
        }
    }
}

/** Pambi speaking: a moving wave while it speaks, and one button to stop it or hear it again. */
@Composable
private fun Voice(
    state: LiveUiState,
    actions: LiveCardActions,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (state.canReplay || state.speaking) {
            Wave(moving = state.speaking)
        } else {
            Icon(
                BubbleIcons.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            stringResource(
                when {
                    state.speaking -> R.string.live_speaking
                    state.canReplay -> R.string.live_spoken
                    else -> R.string.live_no_voice
                },
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (state.canReplay) {
            FilledTonalIconButton(
                onClick = if (state.speaking) actions.onStopSpeaking else actions.onReplay,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    if (state.speaking) BubbleIcons.Stop else BubbleIcons.Speaker,
                    contentDescription =
                        stringResource(if (state.speaking) R.string.ask_stop_speaking else R.string.ask_replay),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** A small wave of bars: it moves while Pambi speaks and rests when it is done. */
@Composable
private fun Wave(moving: Boolean) {
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WAVE_MILLIS), RepeatMode.Restart),
        label = "phase",
    )
    val strength by animateFloatAsState(if (moving) 1f else 0f, tween(MOTION_MEDIUM), label = "strength")
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(28.dp),
    ) {
        BAR_SHAPE.forEachIndexed { i, k ->
            val swing = 0.5f + 0.5f * kotlin.math.sin((phase + i / BAR_SHAPE.size.toFloat()) * 2f * Math.PI.toFloat())
            // At rest the bars keep a gentle wave shape, so it still reads as "voice".
            val rest = REST + REST * k
            val h = (rest + strength * k * swing).coerceIn(rest, 1f)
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

private const val WAVE_MILLIS = 1_100
private const val REST = 0.22f

/** The answer as words, for those who turned words on, use TalkBack, or got no voice. */
@Composable
private fun Words(
    state: LiveUiState,
    answer: ScreenAnswer,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        val shown = stringResource(R.string.ask_section_shown)
        val hidden = stringResource(R.string.ask_section_hidden)
        Text(
            answer.text,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
            maxLines = if (state.expanded) Int.MAX_VALUE else ANSWER_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = actions.onToggleExpanded)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        stateDescription = if (state.expanded) shown else hidden
                    },
        )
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
    val words = problemWords(problem)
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

/** What went wrong and what to do, as one plain sentence (shown, or said by the phone's voice). */
@StringRes
fun problemWords(problem: LiveProblem): Int =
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

// --- what to do next ---

/**
 * At most one thing to do next: "Call 1930" when a scam is likely (dial only; the user presses call), else "Show me"
 * when there are steps. Everything else is behind More.
 */
@Composable
private fun NextAction(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
) {
    val answer = state.answer.takeIf { state.phase == LivePhase.Answer } ?: return
    val call =
        answer.scam
            ?.takeIf { it.verdict == ScamVerdict.LikelyScam }
            ?.actions
            ?.firstOrNull { it.kind == ScamActionKind.Call && it.target != null }
    val report = reportableCheck(state)
    if (report != null && call != null) {
        // A likely scam: both ways out, one under the other (Call 1930 dials only; Report opens the app's report).
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
            NextAction(state.copy(answer = answer.copy(scam = answer.scam?.copy(checkId = null))), actions)
            ReportScamButton(report, actions)
        }
        return
    }
    if (report != null) {
        ReportScamButton(report, actions, modifier)
        return
    }
    when {
        call != null -> {
            val c = toneColors(Tone.Danger)
            Button(
                onClick = { actions.onScamAction(call) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = c.surface, contentColor = c.content),
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = modifier.heightIn(min = 48.dp),
            ) {
                Icon(BubbleIcons.Phone, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(call.label, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
            }
        }

        answer.openApp != null -> {
            val app: OpenApp = answer.openApp ?: return
            Button(
                onClick = { actions.onOpenApp(app) },
                shape = CircleShape,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = modifier.heightIn(min = 48.dp),
            ) {
                Icon(BubbleIcons.OpenLink, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.live_open_app, app.name),
                    modifier = Modifier.padding(start = 8.dp),
                    maxLines = 1,
                )
            }
        }

        answer.steps.isNotEmpty() -> {
            Button(
                onClick = actions.onShowMe,
                shape = CircleShape,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = modifier.heightIn(min = 48.dp),
            ) {
                Icon(BubbleIcons.Touch, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.ask_show_me), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** True when an answer has one next thing worth a chip by the bubble. */
fun hasNextAction(state: LiveUiState): Boolean {
    val answer = state.answer?.takeIf { state.phase == LivePhase.Answer } ?: return false
    val call =
        answer.scam?.takeIf { it.verdict == ScamVerdict.LikelyScam }?.actions?.any {
            it.kind ==
                ScamActionKind.Call
        }
    return call == true || answer.openApp != null || reportableCheck(state) != null
}

/**
 * The scam check this answer can be reported from: a real check (not a first look) that saw signs of a scam. The
 * report itself is started and confirmed in the app, never from the bubble.
 */
fun reportableCheck(state: LiveUiState): String? {
    val scam = state.answer?.takeIf { state.phase == LivePhase.Answer }?.scam ?: return null
    if (!scam.available || scam.verdict == ScamVerdict.NoSigns) return null
    return scam.checkId?.takeIf { it.isNotBlank() }
}

@Composable
private fun ReportScamButton(
    checkId: String,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
) {
    val described = stringResource(R.string.live_report_scam_description)
    Button(
        onClick = { actions.onReportScam(checkId) },
        shape = CircleShape,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = described },
    ) {
        Icon(BubbleIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.live_report_scam), modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

/** Pambi is busy with its voice: listening, looking at the screen, or speaking. The Stop beside the bubble shows. */
fun stopNeeded(state: LiveUiState): Boolean =
    state.phase == LivePhase.Listening || state.phase == LivePhase.Looking || state.speaking

/**
 * What sits beside the bubble while the screen is shared and words are off: the Stop control while Pambi listens,
 * looks or speaks, and, for a few seconds after an answer, its one next thing. No words about the answer.
 */
@Composable
fun LiveControls(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
        modifier = modifier,
    ) {
        // The Stop always fits: the chip takes what room is left.
        if (state.chip && hasNextAction(state)) LiveChip(state, actions, Modifier.weight(1f, fill = false))
        if (stopNeeded(state)) LiveStopButton(state, actions)
    }
}

/** One big Stop, an icon only, always within reach while Pambi listens, looks or speaks. */
@Composable
fun LiveStopButton(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
) {
    val label =
        stringResource(
            when {
                state.phase == LivePhase.Listening -> R.string.live_stop_listening
                state.phase == LivePhase.Looking -> R.string.live_stop_looking
                else -> R.string.ask_stop_speaking
            },
        )
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 8.dp,
        modifier =
            modifier
                .size(STOP_SIZE.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = actions.onStopVoice)
                .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(BubbleIcons.Stop, contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

private const val STOP_SIZE = 52

/**
 * This share's conversation, opened from the bubble's menu: what the user asked and what Pambi answered, oldest
 * first. Shown only when asked for; it goes when the share ends.
 */
@Composable
fun LiveTranscript(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
    maxHeight: Dp = Dp.Unspecified,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        modifier = modifier.widthIn(min = MIN_WIDTH.dp, max = MAX_WIDTH.dp).heightIn(max = maxHeight),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.live_conversation),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = actions.onCloseConversation, modifier = Modifier.size(48.dp)) {
                    Icon(
                        BubbleIcons.Close,
                        contentDescription = stringResource(R.string.live_conversation_close),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(Modifier.padding(end = 12.dp).verticalScroll(rememberScrollState())) {
                if (state.turns.isEmpty()) {
                    Text(
                        stringResource(R.string.live_conversation_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.turns.forEach { turn ->
                    TurnLine(stringResource(R.string.live_conversation_you), turn.heard ?: actionLabel(turn.action))
                    TurnLine(stringResource(R.string.live_conversation_pambi), turn.answer, pambi = true)
                }
            }
        }
    }
}

@Composable
private fun actionLabel(action: ScreenAction): String =
    stringResource(
        when (action) {
            ScreenAction.Translate -> R.string.ask_action_translate
            ScreenAction.ScamCheck -> R.string.ask_action_scam
            else -> R.string.ask_action_explain
        },
    )

@Composable
private fun TurnLine(
    who: String,
    words: String,
    pambi: Boolean = false,
) {
    Column(Modifier.padding(top = 8.dp).semantics(mergeDescendants = true) {}) {
        Text(
            who,
            style = MaterialTheme.typography.labelLarge,
            color = if (pambi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(words, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * The bubble on its own carries what is happening (listening, thinking, speaking). For a few seconds after an
 * answer this one solid chip by the bubble offers its next thing: Call 1930 on a likely scam, or opening the app the
 * next step is in. Nothing else is on the screen.
 */
@Composable
fun LiveChip(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        modifier = modifier.widthIn(max = MAX_WIDTH.dp),
    ) {
        NextAction(state, actions, Modifier.padding(4.dp))
    }
}

/** The bubble's long-press menu while the screen is shared: everything that is not spoken, solid, one per row. */
@Composable
fun LiveMenu(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
    needsYou: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        modifier = modifier.widthIn(min = MIN_WIDTH.dp, max = MAX_WIDTH.dp),
    ) {
        Column(Modifier.padding(vertical = 8.dp, horizontal = 12.dp)) {
            // The first few as the same big buttons a tap on the bubble shows; the rest as rows.
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            ) {
                if (needsYou) {
                    BigOption(
                        BubbleIcons.ShieldCheck,
                        stringResource(
                            R.string.live_needs_you,
                        ),
                        accent = true,
                        onClick = {
                            actions.onCloseMenu()
                            actions.onOpenNeedsYou()
                        },
                    )
                }
                BigOption(BubbleIcons.Stop, stringResource(R.string.live_stop_sharing), onClick = {
                    actions.onCloseMenu()
                    actions.onStop()
                })
                BigOption(BubbleIcons.Words, stringResource(R.string.live_conversation), onClick = {
                    actions.onCloseMenu()
                    actions.onOpenConversation()
                })
            }
            More(
                state.copy(
                    phase =
                        if (state.answer !=
                            null
                        ) {
                            LivePhase.Answer
                        } else {
                            state.phase
                        },
                ),
                actions,
                menu = true,
            ) {
                actions.onCloseMenu()
            }
            MoreRow(BubbleIcons.Close, stringResource(R.string.live_menu_close)) { actions.onCloseMenu() }
        }
    }
}

/** The rest of the bubble's menu, opened with More: one row each, solid, 48dp tall. */
@Composable
private fun More(
    state: LiveUiState,
    actions: LiveCardActions,
    modifier: Modifier = Modifier,
    menu: Boolean = false,
    close: () -> Unit,
) {
    val answer = state.answer.takeIf { state.phase == LivePhase.Answer }
    val busy = state.phase == LivePhase.Looking
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        MoreRow(BubbleIcons.Info, stringResource(R.string.ask_action_explain), enabled = !busy) {
            close()
            actions.onQuick(ScreenAction.Explain)
        }
        MoreRow(BubbleIcons.Translate, stringResource(R.string.ask_action_translate), enabled = !busy) {
            close()
            actions.onQuick(ScreenAction.Translate)
        }
        MoreRow(BubbleIcons.Shield, stringResource(R.string.ask_action_scam), enabled = !busy) {
            close()
            actions.onQuick(ScreenAction.ScamCheck)
        }
        // A likely scam's other ways out (Report), beside the Call shown above.
        val scam = answer?.scam
        scam
            ?.actions
            ?.filter { it.target != null }
            ?.filterNot { it.kind == ScamActionKind.Call && scam.verdict == ScamVerdict.LikelyScam }
            ?.forEach { a ->
                MoreRow(if (a.kind == ScamActionKind.Call) BubbleIcons.Phone else BubbleIcons.OpenLink, a.label) {
                    close()
                    actions.onScamAction(a)
                }
            }
        reportableCheck(state)?.let { id ->
            MoreRow(BubbleIcons.Shield, stringResource(R.string.live_report_scam)) {
                close()
                actions.onReportScam(id)
            }
        }
        if (answer?.suggestedGoal?.isNotBlank() == true) {
            MoreRow(BubbleIcons.Sparkle, stringResource(R.string.ask_action_do)) {
                close()
                actions.onDoForMe()
            }
        }
        MoreRow(
            BubbleIcons.Words,
            stringResource(if (state.showWords) R.string.live_words_hide else R.string.live_words_show),
        ) {
            close()
            actions.onToggleWords()
        }
        if (!menu) {
            MoreRow(BubbleIcons.Minimise, stringResource(R.string.live_tuck_away)) {
                close()
                actions.onTuckAway()
            }
        } else {
            MoreRow(BubbleIcons.Minimise, stringResource(R.string.bubble_action_minimise)) {
                close()
                actions.onMinimise()
            }
        }
    }
}

@Composable
private fun MoreRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp)
                .alpha(if (enabled) 1f else DISABLED_ALPHA),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

private const val DISABLED_ALPHA = 0.38f
