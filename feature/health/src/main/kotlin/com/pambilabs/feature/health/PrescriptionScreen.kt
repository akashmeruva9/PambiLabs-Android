package com.pambilabs.feature.health

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.LineField
import com.pambilabs.core.data.health.ReadFailure
import com.pambilabs.core.data.health.Reorder
import com.pambilabs.core.data.health.Timing
import com.pambilabs.core.designsystem.PambiActionRow
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiInfoNote
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun PrescriptionRoute(
    onBack: () -> Unit,
    onRetake: () -> Unit,
    onSetReminders: (prescriptionId: String) -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PrescriptionViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang = speechLanguage()
    LaunchedEffect(state.effect) {
        when (val effect = state.effect) {
            is RxEffect.OpenChat -> onOpenChat(effect.chatId)
            RxEffect.Closed -> onBack()
            null -> return@LaunchedEffect
        }
        viewModel.onEffectHandled()
    }
    val orderText = stringResource(R.string.health_order_message, state.id)
    PrescriptionScreen(
        state = state,
        actions =
            RxActions(
                onBack = onBack,
                onRetry = viewModel::load,
                onRetake = onRetake,
                onTypeLines = viewModel::onTypeLines,
                onLineChanged = viewModel::onLineChanged,
                onAddLine = viewModel::onAddLine,
                onRemoveLine = viewModel::onRemoveLine,
                onConfirm = viewModel::onConfirm,
                onChangeLines = viewModel::onChangeLines,
                onCancelChanges = viewModel::onCancelChanges,
                onReadAloud = { viewModel.onReadAloud(lang) },
                onReplay = { viewModel.onReplay(lang) },
                onStop = viewModel::onStopSpeaking,
                onSetReminders = { onSetReminders(state.id) },
                onOrder = { viewModel.onOrder(orderText) },
                onDelete = viewModel::onDeleteClicked,
                onDeleteConfirmed = viewModel::onDeleteConfirmed,
                onDeleteDismissed = viewModel::onDeleteDismissed,
                onMessageShown = viewModel::onMessageShown,
            ),
        modifier = modifier,
    )
}

/** The app's language as the speech calls want it ("hi-IN"); the server falls back to English. */
@Composable
private fun speechLanguage(): String = "${LocalConfiguration.current.locales[0].language}-IN"

internal data class RxActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRetake: () -> Unit = {},
    val onTypeLines: () -> Unit = {},
    val onLineChanged: (Long, LineChange) -> Unit = { _, _ -> },
    val onAddLine: () -> Unit = {},
    val onRemoveLine: (Long) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onChangeLines: () -> Unit = {},
    val onCancelChanges: () -> Unit = {},
    val onReadAloud: () -> Unit = {},
    val onReplay: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onSetReminders: () -> Unit = {},
    val onOrder: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onDeleteConfirmed: () -> Unit = {},
    val onDeleteDismissed: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
)

@Composable
internal fun PrescriptionScreen(
    state: PrescriptionUiState,
    actions: RxActions,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val message = state.message?.let { stringResource(it.messageRes()) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            actions.onMessageShown()
        }
    }
    val title =
        state.date?.let {
            stringResource(R.string.health_rx_title, it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
        }
            ?: stringResource(R.string.health_rx_title_undated)
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "top") { HealthTopBar(title, actions.onBack) }
            when (state.phase) {
                RxPhase.Loading -> {
                    item(key = "loading") { WorkingState(stringResource(R.string.health_loading)) }
                }

                RxPhase.LoadError -> {
                    item(key = "error") { ErrorState(state.loadError ?: HealthError.Unknown, actions.onRetry) }
                }

                RxPhase.Reading -> {
                    if (state.photoPath != null) item(key = "photo") { Photo(state.photoPath) }
                    item(key = "reading") {
                        WorkingState(
                            stringResource(R.string.health_reading_title),
                            detail =
                                stringResource(
                                    if (state.slow) R.string.health_reading_slow else R.string.health_reading_body,
                                ),
                        )
                    }
                }

                RxPhase.Failed -> {
                    if (state.photoPath != null) item(key = "photo") { Photo(state.photoPath) }
                    item(key = "failed") { Failed(state.failure, actions) }
                }

                RxPhase.Checking -> {
                    checking(state, actions)
                }

                RxPhase.Confirmed -> {
                    confirmed(state, actions)
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
    if (state.confirmingDelete) {
        AlertDialog(
            onDismissRequest = actions.onDeleteDismissed,
            title = { Text(stringResource(R.string.health_delete_title)) },
            text = { Text(stringResource(R.string.health_delete_body)) },
            confirmButton = {
                TextButton(onClick = actions.onDeleteConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.health_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onDeleteDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.health_cancel))
                }
            },
        )
    }
}

/** The photo the user took, so each line can be checked against it. Never sent back by the server. */
@Composable
private fun Photo(path: String?) {
    val bitmap = rememberThumbnail(path, maxSide = THUMBNAIL_SIDE)
    val shape = RoundedCornerShape(16.dp)
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.health_photo),
            contentScale = ContentScale.Fit,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .clip(shape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        )
    } else {
        PambiInfoNote(stringResource(R.string.health_photo_none), icon = HealthIcons.Image)
    }
}

private const val THUMBNAIL_SIDE = 1024

@Composable
private fun Failed(
    failure: ReadFailure?,
    actions: RxActions,
) {
    val what =
        when (failure) {
            ReadFailure.Unreadable -> R.string.health_failed_unreadable
            ReadFailure.NotAPrescription -> R.string.health_failed_not_rx
            ReadFailure.ReaderOff -> R.string.health_failed_reader_off
            ReadFailure.Error, null -> R.string.health_failed_error
        }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(what),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(stringResource(R.string.health_failed_next), style = MaterialTheme.typography.bodyLarge)
        Button(
            onClick = actions.onRetake,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Icon(HealthIcons.Camera, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.health_retake), modifier = Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            onClick = actions.onTypeLines,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text(stringResource(R.string.health_type_lines)) }
    }
}

// --- checking: every line editable, unclear fields empty and marked ---

private fun LazyListScope.checking(
    state: PrescriptionUiState,
    actions: RxActions,
) {
    item(key = "check-head") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.health_check_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.health_check_body), style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (state.changing) {
        item(key = "change-note") {
            PambiInfoNote(stringResource(R.string.health_change_note), accent = true)
        }
    }
    item(key = "photo") { Photo(state.photoPath) }
    itemsIndexed(state.lines, key = { _, line -> line.key }) { index, line ->
        LineEditor(index + 1, line, state.showMissing, actions)
    }
    item(key = "add-line") {
        OutlinedButton(
            onClick = actions.onAddLine,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(HealthIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.health_add_line), modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (state.showMissing && state.lines.any { it.medicine.isBlank() }) {
        item(key = "missing") {
            Text(
                stringResource(R.string.health_need_medicine),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    item(key = "confirm") {
        Button(
            onClick = actions.onConfirm,
            enabled = state.canConfirm,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(if (state.saving) R.string.health_saving else R.string.health_confirm))
        }
    }
    if (state.changing) {
        item(key = "cancel") {
            TextButton(onClick = actions.onCancelChanges, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.health_cancel_changes))
            }
        }
    }
    item(key = "not-doctor") { PambiInfoNote(stringResource(R.string.health_not_doctor)) }
}

private fun <T> LazyListScope.itemsIndexed(
    list: List<T>,
    key: (Int, T) -> Any,
    content: @Composable (Int, T) -> Unit,
) = items(list.size, key = { key(it, list[it]) }) { content(it, list[it]) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LineEditor(
    number: Int,
    line: EditableLine,
    showMissing: Boolean,
    actions: RxActions,
) {
    val colors = MaterialTheme.colorScheme
    val marked = line.needsCheck
    val shape = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(if (marked) 2.dp else 1.dp, if (marked) colors.error else colors.outlineVariant, shape)
                .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.health_line_title, number),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            IconButton(onClick = { actions.onRemoveLine(line.key) }, modifier = Modifier.size(48.dp)) {
                Icon(HealthIcons.Delete, contentDescription = stringResource(R.string.health_remove_line, number))
            }
        }
        line.asWritten?.let {
            Text(
                stringResource(R.string.health_line_as_written, it),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        if (marked) Unclear(stringResource(R.string.health_unclear))
        if (line.reorder == Reorder.Restricted) {
            PambiInfoNote(stringResource(R.string.health_restricted), icon = HealthIcons.Lock)
        }
        Field(
            R.string.health_field_medicine,
            line.medicine,
            line.isMarked(LineField.Medicine) || (showMissing && line.medicine.isBlank()),
            KeyboardCapitalization.Words,
        ) { actions.onLineChanged(line.key, LineChange.Medicine(it)) }
        Field(R.string.health_field_strength, line.strength, line.isMarked(LineField.Strength)) {
            actions.onLineChanged(line.key, LineChange.Strength(it))
        }
        Field(R.string.health_field_dose, line.dose, line.isMarked(LineField.Dose)) {
            actions.onLineChanged(line.key, LineChange.Dose(it))
        }
        Field(
            R.string.health_field_frequency,
            line.frequency,
            line.isMarked(LineField.Frequency),
            hint = R.string.health_field_frequency_hint,
        ) { actions.onLineChanged(line.key, LineChange.Frequency(it)) }
        Field(
            R.string.health_field_duration,
            line.durationDays,
            line.isMarked(LineField.DurationDays),
            keyboard = KeyboardType.Number,
        ) { actions.onLineChanged(line.key, LineChange.Days(it)) }
        Text(
            if (line.isMarked(LineField.Timing)) {
                stringResource(R.string.health_unclear_field, stringResource(R.string.health_timing))
            } else {
                stringResource(R.string.health_timing)
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (line.isMarked(LineField.Timing)) colors.error else colors.onSurface,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TIMINGS.forEach { (timing, label) ->
                FilterChip(
                    selected = line.timing == timing,
                    onClick = {
                        actions.onLineChanged(
                            line.key,
                            LineChange.TimingOf(
                                if (line.timing ==
                                    timing
                                ) {
                                    null
                                } else {
                                    timing
                                },
                            ),
                        )
                    },
                    label = { Text(stringResource(label), style = MaterialTheme.typography.bodyLarge) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

private val TIMINGS =
    listOf(
        Timing.BeforeFood to R.string.health_timing_before,
        Timing.AfterFood to R.string.health_timing_after,
        Timing.Any to R.string.health_timing_any,
    )

@Composable
private fun Unclear(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            HealthIcons.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 2.dp).size(20.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/**
 * A plain text field: the keyboard's own microphone works in it, so a field can be spoken. A field that could not
 * be read starts empty and is marked; the app never fills it in.
 */
@Composable
private fun Field(
    label: Int,
    value: String,
    unclear: Boolean,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    keyboard: KeyboardType = KeyboardType.Text,
    hint: Int? = null,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        placeholder = hint?.let { { Text(stringResource(it)) } },
        isError = unclear,
        supportingText =
            if (unclear) {
                { Text(stringResource(R.string.health_unclear_field, stringResource(label))) }
            } else {
                null
            },
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium,
        keyboardOptions =
            KeyboardOptions(
                capitalization = capitalization,
                keyboardType = keyboard,
                imeAction = ImeAction.Next,
            ),
        modifier = Modifier.fillMaxWidth(),
    )
}

// --- confirmed: read aloud, reminders, reorder ---

private fun LazyListScope.confirmed(
    state: PrescriptionUiState,
    actions: RxActions,
) {
    item(key = "confirmed") {
        val on =
            state.confirmedAt
                ?.atZone(
                    ZoneId.systemDefault(),
                )?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        PambiInfoNote(
            if (on !=
                null
            ) {
                stringResource(R.string.health_confirmed_on, on)
            } else {
                stringResource(R.string.health_rx_confirmed)
            },
            accent = true,
            icon = HealthIcons.Check,
        )
    }
    item(key = "speech") { SpeechPanel(state.speech, actions) }
    itemsIndexed(state.lines, key = { _, line -> line.key }) { index, line -> LineCard(index + 1, line) }
    item(key = "actions") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = actions.onSetReminders,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(HealthIcons.Alarm, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.health_set_reminders), modifier = Modifier.padding(start = 8.dp))
            }
            if (state.canReorder) {
                OutlinedButton(
                    onClick = actions.onOrder,
                    enabled = !state.ordering,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Icon(HealthIcons.Cart, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.health_order), modifier = Modifier.padding(start = 8.dp))
                }
                PambiInfoNote(stringResource(R.string.health_order_note))
            } else {
                PambiInfoNote(stringResource(R.string.health_order_none), icon = HealthIcons.Lock)
            }
            PambiGroupedCard {
                PambiActionRow(
                    HealthIcons.Document,
                    stringResource(R.string.health_change_lines),
                    actions.onChangeLines,
                )
                PambiActionRow(
                    HealthIcons.Delete,
                    stringResource(R.string.health_delete_rx),
                    actions.onDelete,
                    danger = true,
                )
            }
            PambiInfoNote(stringResource(R.string.health_not_doctor))
        }
    }
}

@Composable
private fun LineCard(
    number: Int,
    line: EditableLine,
) {
    PambiGroupedCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.health_line_title, number),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                listOf(line.medicine, line.strength).filter { it.isNotBlank() }.joinToString(" "),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
            Value(R.string.health_field_dose, line.dose)
            Value(
                R.string.health_field_frequency,
                if (line.frequency.equals(
                        SOS,
                        ignoreCase = true,
                    )
                ) {
                    stringResource(R.string.health_frequency_sos)
                } else {
                    line.frequency
                },
            )
            line.timing?.let { t ->
                Value(R.string.health_timing, stringResource(TIMINGS.first { it.first == t }.second))
            }
            line.durationDays.toIntOrNull()?.let {
                Value(R.string.health_field_duration, pluralStringResource(R.plurals.health_days, it, it))
            }
            if (line.reorder == Reorder.Restricted) {
                PambiInfoNote(stringResource(R.string.health_restricted), icon = HealthIcons.Lock)
            }
        }
    }
}

private const val SOS = "sos"

@Composable
private fun Value(
    label: Int,
    value: String,
) {
    if (value.isBlank()) return
    Text(
        stringResource(R.string.health_line_value, stringResource(label), value),
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun SpeechPanel(
    speech: SpeechState,
    actions: RxActions,
) {
    PambiGroupedCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(HealthIcons.Speaker, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.health_read_aloud),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 10.dp).semantics { heading() },
                )
            }
            when (speech) {
                SpeechState.Idle -> {
                    Text(stringResource(R.string.health_read_preface), style = MaterialTheme.typography.bodyLarge)
                    SpeechButton(HealthIcons.Speaker, R.string.health_read_aloud, actions.onReadAloud)
                }

                SpeechState.Loading -> {
                    WorkingState(stringResource(R.string.health_reading_aloud))
                }

                is SpeechState.Failed -> {
                    Text(
                        stringResource(speech.error.messageRes()),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    SpeechButton(HealthIcons.Replay, R.string.health_retry, actions.onReadAloud)
                }

                is SpeechState.Speaking -> {
                    if (speech.silent) {
                        Text(
                            stringResource(R.string.health_error_speech_off),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    speech.parts.forEachIndexed { index, part ->
                        val now = index == speech.current
                        Text(
                            part.text,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (now) FontWeight.Bold else FontWeight.Normal,
                            color = if (now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = if (now) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                        )
                    }
                    if (speech.current != null) {
                        SpeechButton(HealthIcons.Stop, R.string.health_stop, actions.onStop)
                    } else {
                        SpeechButton(HealthIcons.Replay, R.string.health_replay, actions.onReplay)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeechButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: Int,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick, shape = CircleShape, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(label), modifier = Modifier.padding(start = 8.dp))
    }
}
