package com.pambilabs.feature.chat

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val PillShape = RoundedCornerShape(28.dp)
private const val SECONDS_PER_MINUTE = 60

/** One entry in the composer's ＋ menu: an action the app already has, in one tap from the chat. */
@Immutable
internal class ComposerOption(
    @StringRes val label: Int,
    @StringRes val hint: Int,
    @DrawableRes val icon: Int,
    val onClick: () -> Unit,
)

/**
 * Where the user writes: a rounded pill with ＋ (more ways to ask) at the start, the text, and at the end the mic
 * (always there, so voice is never more than one tap away) next to send when there is text, or voice mode when not.
 */
@Composable
internal fun Composer(
    state: ChatUiState,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit,
    modifier: Modifier = Modifier,
    options: List<ComposerOption> = emptyList(),
    onVoiceMode: (() -> Unit)? = null,
) {
    var showOptions by rememberSaveable { mutableStateOf(false) }
    Pill(modifier) {
        if (options.isNotEmpty()) {
            IconButton(
                onClick = { showOptions = true },
                modifier = Modifier.padding(start = 4.dp).size(48.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_add),
                    contentDescription = stringResource(R.string.chat_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextField(
            value = state.input,
            onValueChange = onInputChanged,
            placeholder = {
                Text(
                    stringResource(R.string.chat_input_hint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(end = 6.dp, bottom = 6.dp, top = 6.dp),
        ) {
            IconButton(onClick = onMic, modifier = Modifier.size(48.dp)) {
                Icon(
                    painterResource(R.drawable.ic_mic),
                    contentDescription = stringResource(R.string.chat_mic_start),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                state.canSend -> {
                    PrimaryRoundButton(
                        onClick = onSend,
                        icon = R.drawable.ic_arrow_up,
                        label = stringResource(R.string.chat_send),
                    )
                }

                onVoiceMode != null -> {
                    PrimaryRoundButton(
                        onClick = onVoiceMode,
                        icon = R.drawable.ic_waveform,
                        label = stringResource(R.string.chat_voice_mode),
                    )
                }
            }
        }
    }
    if (showOptions) {
        ComposerOptionsSheet(
            options = options,
            onDismiss = { showOptions = false },
        )
    }
}

@Composable
private fun PrimaryRoundButton(
    onClick: () -> Unit,
    @DrawableRes icon: Int,
    label: String,
) {
    FilledIconButton(
        onClick = onClick,
        colors =
            IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        modifier = Modifier.size(48.dp),
    ) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

/** The ＋ menu: a short list of things Pambi can also do from here. Each row is one tap and at least 56dp tall. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComposerOptionsSheet(
    options: List<ComposerOption>,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            text = stringResource(R.string.chat_options_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
        )
        Column(modifier = Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            options.forEach { option ->
                OptionRow(option) {
                    onDismiss()
                    option.onClick()
                }
            }
        }
    }
}

@Composable
private fun OptionRow(
    option: ComposerOption,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
        ) {
            Icon(
                painterResource(option.icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.padding(start = 16.dp).weight(1f)) {
            Text(text = stringResource(option.label), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(option.hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
