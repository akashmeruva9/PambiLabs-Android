package com.pambilabs.feature.chat.voice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.feature.chat.R

/** Voice mode, full screen over the chat. Back ends it, like the End button. */
@Composable
internal fun VoiceModeDialog(
    state: VoiceModeUiState,
    onTalk: () -> Unit,
    onStop: () -> Unit,
    onEnd: () -> Unit,
    onOpenReview: (MessageLink?) -> Unit,
) {
    Dialog(
        onDismissRequest = onEnd,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        VoiceModeScreen(state, onTalk, onStop, onEnd, onOpenReview)
    }
}

/**
 * Big and calm: what Pambi is doing in one line, the last turn in large type (for low vision), a ring that grows with
 * the user's voice, and two big buttons. When a task needs the user's OK it says so and offers the review; it has no
 * way to approve anything.
 */
@Composable
internal fun VoiceModeScreen(
    state: VoiceModeUiState,
    onTalk: () -> Unit,
    onStop: () -> Unit,
    onEnd: () -> Unit,
    onOpenReview: (MessageLink?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.voice_mode_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp).semantics { heading() },
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                Orb(state)
                Text(
                    text = stringResource(phaseText(state.phase)),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                state.notice?.takeIf { state.phase == VoicePhase.Paused }?.let { notice ->
                    Text(
                        text = stringResource(noticeText(notice)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                state.heard?.let { Turn(label = stringResource(R.string.voice_mode_you_said), text = it) }
                state.reply?.let { Turn(label = stringResource(R.string.voice_mode_pambi_said), text = it) }
                if (state.needsYou) NeedsYouCard(onOpen = { onOpenReview(state.reviewLink) })
            }
            Buttons(state, onTalk, onStop, onEnd)
        }
    }
}

@Composable
private fun Orb(state: VoiceModeUiState) {
    val target =
        when (state.phase) {
            VoicePhase.Listening -> 1f + state.level * 0.6f
            VoicePhase.Speaking -> 1.15f
            else -> 1f
        }
    val scale by animateFloatAsState(target, tween(durationMillis = 120), label = "orb")
    val active = state.phase == VoicePhase.Listening || state.phase == VoicePhase.Speaking
    val colors = MaterialTheme.colorScheme
    val icon = if (state.phase == VoicePhase.Speaking) R.drawable.ic_waveform else R.drawable.ic_mic
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(160.dp)) {
        Box(
            modifier =
                Modifier
                    .size(120.dp)
                    .scale(scale)
                    .background(
                        if (active) colors.primaryContainer else colors.surfaceContainerHigh,
                        CircleShape,
                    ),
        )
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
    }
}

/** One side of the last turn, large. */
@Composable
private fun Turn(
    label: String,
    text: String,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = text, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun NeedsYouCard(onOpen: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.voice_mode_needs_you),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(R.string.voice_mode_open_review), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Buttons(
    state: VoiceModeUiState,
    onTalk: () -> Unit,
    onStop: () -> Unit,
    onEnd: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        val big = Modifier.weight(1f).heightIn(min = 64.dp)
        if (state.isBusy) {
            OutlinedButton(onClick = onStop, modifier = big) {
                Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(24.dp))
                Text(
                    stringResource(R.string.voice_mode_stop),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        } else if (state.needsYou) {
            // The review is the main thing to do now; Talk steps back.
            OutlinedButton(onClick = onTalk, modifier = big) { TalkLabel() }
        } else {
            Button(onClick = onTalk, modifier = big) { TalkLabel() }
        }
        FilledTonalButton(onClick = onEnd, modifier = big) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(24.dp))
            Text(
                stringResource(R.string.voice_mode_end),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun TalkLabel() {
    Icon(painterResource(R.drawable.ic_mic), contentDescription = null, modifier = Modifier.size(24.dp))
    Text(
        stringResource(R.string.voice_mode_talk),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 8.dp),
    )
}

private fun phaseText(phase: VoicePhase): Int =
    when (phase) {
        VoicePhase.Listening -> R.string.voice_mode_listening
        VoicePhase.Sending -> R.string.voice_mode_sending
        VoicePhase.Thinking -> R.string.voice_mode_thinking
        VoicePhase.Speaking -> R.string.voice_mode_speaking
        VoicePhase.NeedsYou -> R.string.voice_mode_waiting_for_you
        VoicePhase.Paused, VoicePhase.Off -> R.string.voice_mode_paused
    }

private fun noticeText(notice: VoiceModeNotice): Int =
    when (notice) {
        VoiceModeNotice.NothingHeard -> R.string.voice_mode_nothing_heard
        VoiceModeNotice.NoConnection -> R.string.chat_voice_no_connection
        VoiceModeNotice.Failed -> R.string.chat_voice_failed
        VoiceModeNotice.MicUnavailable -> R.string.chat_voice_mic_unavailable
        VoiceModeNotice.SlowReply -> R.string.voice_mode_slow_reply
    }
