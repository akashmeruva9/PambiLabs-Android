package com.pambilabs.feature.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val PillShape = RoundedCornerShape(28.dp)
private const val SECONDS_PER_MINUTE = 60

/** Where the user writes: a rounded pill with the text, and a send button once there is something to send, else the mic. */
@Composable
internal fun Composer(
    state: ChatUiState,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Pill(modifier) {
        TextField(
            value = state.input,
            onValueChange = onInputChanged,
            placeholder = { Text(stringResource(R.string.chat_input_hint)) },
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            maxLines = 5,
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            modifier = Modifier.weight(1f),
        )
        Box(modifier = Modifier.padding(end = 6.dp, bottom = 6.dp, top = 6.dp)) {
            if (state.canSend) {
                FilledIconButton(
                    onClick = onSend,
                    colors =
                        IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_arrow_up),
                        contentDescription = stringResource(R.string.chat_send),
                    )
                }
            } else {
                FilledTonalIconButton(onClick = onMic, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_mic),
                        contentDescription = stringResource(R.string.chat_mic_start),
                    )
                }
            }
        }
    }
}

/** While speaking: a pulsing dot, the time, and the two choices. */
@Composable
internal fun RecordingBar(
    seconds: Int,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val time =
        String.format(
            LocalConfiguration.current.locales[0],
            "%d:%02d",
            seconds / SECONDS_PER_MINUTE,
            seconds % SECONDS_PER_MINUTE,
        )
    val pulse by rememberInfiniteTransition(label = "recording").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse),
        label = "pulse",
    )
    Pill(modifier) {
        // Icons, not words, so the time always has room: cancel on the left, send on the right.
        IconButton(onClick = onCancel, modifier = Modifier.padding(start = 6.dp).size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.chat_mic_cancel),
            )
        }
        Box(
            modifier =
                Modifier
                    .padding(start = 8.dp)
                    .size(10.dp)
                    .alpha(pulse)
                    .background(MaterialTheme.colorScheme.error, CircleShape),
        )
        Text(
            text = stringResource(R.string.chat_voice_listening, time),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        FilledIconButton(
            onClick = onStop,
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            modifier = Modifier.padding(end = 6.dp, top = 6.dp, bottom = 6.dp).size(48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_up),
                contentDescription = stringResource(R.string.chat_mic_stop),
            )
        }
    }
}

@Composable
internal fun SendingBar(modifier: Modifier = Modifier) {
    Pill(modifier) {
        CircularProgressIndicator(modifier = Modifier.padding(start = 20.dp).size(20.dp), strokeWidth = 2.dp)
        Text(
            text = stringResource(R.string.chat_voice_sending),
            style = MaterialTheme.typography.bodyLarge,
            modifier =
                Modifier.padding(start = 14.dp, top = 16.dp, bottom = 16.dp).semantics {
                    liveRegion =
                        LiveRegionMode.Polite
                },
        )
    }
}

@Composable
private fun Pill(
    modifier: Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, content = content)
    }
}
