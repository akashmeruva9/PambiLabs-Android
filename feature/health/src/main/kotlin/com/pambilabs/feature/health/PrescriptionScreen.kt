package com.pambilabs.feature.health

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthLimits
import com.pambilabs.core.data.health.LineField
import com.pambilabs.core.data.health.ReadFailure
import com.pambilabs.core.data.health.Reorder
import com.pambilabs.core.data.health.Timing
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
    // A human message: the date and the medicines, never the internal id. The backend finds the prescription itself.
    val orderDate = state.date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val orderText =
        if (orderDate == null) {
            stringResource(R.string.health_order_message_undated, state.orderMedicines)
        } else {
            stringResource(R.string.health_order_message, orderDate, state.orderMedicines)
        }
    PrescriptionScreen(
        state = state,
        actions =
            RxActions(
                onBack = onBack,
                onRetry = viewModel::load,
                onRetake = onRetake,
                onTypeLines = viewModel::onTypeLines,
                onLineChanged = viewModel::onLineChanged,
                onEditLine = viewModel::onEditLine,
                onEditDone = viewModel::onEditDone,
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
    val onEditLine: (Long) -> Unit = {},
    val onEditDone: () -> Unit = {},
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
    val barHeight = rememberPinnedHeight()
    val density = LocalDensity.current
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomRoom(barHeight.value)),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "top") { HealthTopBar(title, actions.onBack) }
            when (state.phase) {
                RxPhase.Loading -> {
                    item(key = "loading") { WorkingState(stringResource(R.string.health_loading), skeleton = true) }
                }

                RxPhase.LoadError -> {
                    item(key = "error") { ErrorState(state.loadError ?: HealthError.Unknown, actions.onRetry) }
                }

                RxPhase.Reading -> {
                    if (state.photoPath != null) item(key = "photo") { Photo(state.photoPath, dim = true) }
                    item(key = "reading") { Reading(state.slow) }
                }

                RxPhase.Failed -> {
                    if (state.photoPath != null) item(key = "photo") { Photo(state.photoPath, dim = true) }
                    item(key = "failed") { Failed(state.failure) }
                }

                RxPhase.Checking -> {
                    checking(state, actions)
                }

                RxPhase.Confirmed -> {
                    confirmed(state, actions)
                }
            }
        }
        Column(modifier = Modifier.align(Alignment.BottomCenter).reportHeight(density, barHeight)) {
            SnackbarHost(snackbar)
            when (state.phase) {
                RxPhase.Failed -> FailedActions(actions)
                RxPhase.Checking -> ConfirmBar(state, actions)
                RxPhase.Confirmed -> ConfirmedActions(state, actions)
                else -> Unit
            }
        }
    }
    val editing = state.lines.indexOfFirst { it.key == state.editing }
    if (state.phase == RxPhase.Checking && editing >= 0) {
        LineSheet(editing + 1, state.lines[editing], state.showMissing, actions)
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
private fun Photo(
    path: String?,
    dim: Boolean = false,
) {
    val bitmap = rememberThumbnail(path, maxSide = THUMBNAIL_SIDE)
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.health_photo),
            contentScale = ContentScale.Fit,
            modifier =
                Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .heightIn(max = if (dim) 200.dp else 320.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .alpha(if (dim) DIM_ALPHA else 1f),
        )
    } else {
        QuietNote(
            stringResource(R.string.health_photo_none),
            icon = HealthIcons.Image,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

private const val THUMBNAIL_SIDE = 1024
private const val DIM_ALPHA = 0.6f

/** Pambi is reading: what is happening in words, and a hint of the lines to come. */
@Composable
private fun Reading(slow: Boolean) {
    Column {
        WorkingState(
            stringResource(R.string.health_reading_title),
            icon = HealthIcons.Document,
            skeleton = true,
            detail = null,
        )
        AnimatedContent(
            slow,
            transitionSpec = { fadeIn(tween(MOTION_MS)) togetherWith fadeOut(tween(MOTION_MS)) },
            label = "slow",
            modifier = Modifier.fillMaxWidth(),
        ) { isSlow ->
            QuietNote(
                stringResource(if (isSlow) R.string.health_reading_slow else R.string.health_reading_body),
                icon = if (isSlow) HealthIcons.Alarm else HealthIcons.Info,
                tone = Tone.Neutral,
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private const val MOTION_MS = 250

@Composable
private fun Failed(failure: ReadFailure?) {
    val what =
        when (failure) {
            ReadFailure.Unreadable -> R.string.health_failed_unreadable
            ReadFailure.NotAPrescription -> R.string.health_failed_not_rx
            ReadFailure.ReaderOff -> R.string.health_failed_reader_off
            ReadFailure.Error, null -> R.string.health_failed_error
        }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 32.dp),
    ) {
        SoftIcon(HealthIcons.Warning, tone = Tone.Check, size = 56.dp)
        Text(
            stringResource(what),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(
            stringResource(R.string.health_failed_next),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FailedActions(actions: RxActions) {
    BottomActions {
        Button(
            onClick = actions.onRetake,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Icon(HealthIcons.Camera, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.health_retake), modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = actions.onTypeLines, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.health_type_lines))
        }
    }
}

// --- checking: read each line first, tap one to fix it in a sheet ---

private fun LazyListScope.checking(
    state: PrescriptionUiState,
    actions: RxActions,
) {
    item(key = "check-head") {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
        ) {
            Text(
                stringResource(R.string.health_check_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.health_check_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (state.changing) {
        item(key = "change-note") {
            QuietNote(
                stringResource(R.string.health_change_note),
                icon = HealthIcons.Info,
                tone = Tone.Accent,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
    item(key = "photo") { Photo(state.photoPath) }
    val marked = state.lines.count { it.needsCheck }
    if (marked > 0) {
        item(key = "marked") {
            QuietNote(
                pluralStringResource(R.plurals.health_still_marked, marked, marked),
                icon = HealthIcons.Warning,
                tone = Tone.Check,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
    item(key = "lines") {
        RowGroup(Modifier.padding(top = 16.dp).animateContentSize()) {
            state.lines.forEachIndexed { index, line ->
                LineRow(
                    number = index + 1,
                    line = line,
                    showMissing = state.showMissing,
                    onEdit = { actions.onEditLine(line.key) },
                )
                RowDivider(startIndent = 16.dp)
            }
            if (state.lines.size < HealthLimits.MAX_LINES) AddLineRow(actions.onAddLine)
        }
    }
    item(key = "not-doctor") {
        QuietNote(stringResource(R.string.health_not_doctor), modifier = Modifier.padding(top = 20.dp))
    }
}

/** "Confirm 3 medicines", pinned. The user's own tap; nothing is confirmed for them. */
@Composable
private fun ConfirmBar(
    state: PrescriptionUiState,
    actions: RxActions,
) {
    val missing = state.showMissing && state.lines.any { it.medicine.isBlank() }
    BottomActions {
        if (missing) {
            QuietNote(
                stringResource(R.string.health_need_medicine),
                icon = HealthIcons.Warning,
                tone = Tone.Danger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Button(
            onClick = actions.onConfirm,
            enabled = state.canConfirm,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(
                if (state.saving) {
                    stringResource(R.string.health_saving)
                } else {
                    pluralStringResource(R.plurals.health_confirm_count, state.lines.size, state.lines.size)
                },
            )
        }
        if (state.changing) {
            TextButton(onClick = actions.onCancelChanges, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.health_cancel_changes))
            }
        }
    }
}

@Composable
private fun AddLineRow(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp),
    ) {
        SoftIcon(HealthIcons.Add, tone = Tone.Accent, size = 32.dp)
        Text(
            stringResource(R.string.health_add_line),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/**
 * One medicine as a sentence: "Pantocid 40 mg", then "1 tablet · morning · before food · 10 days". A line that
 * needs checking is tinted amber and says so in words. With [onEdit], the row opens the edit sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LineRow(
    number: Int,
    line: EditableLine,
    showMissing: Boolean = false,
    onEdit: (() -> Unit)? = null,
) {
    val check = toneColors(Tone.Check)
    val marked = onEdit != null && line.needsCheck
    val editLabel = stringResource(R.string.health_edit_line, number)
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .then(if (marked) Modifier.background(check.container) else Modifier)
                .then(
                    if (onEdit != null) {
                        Modifier.clickable(role = Role.Button, onClickLabel = editLabel, onClick = onEdit)
                    } else {
                        Modifier
                    },
                ).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
    ) {
        NumberBadge(number, if (marked) Tone.Check else Tone.Neutral)
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 8.dp),
        ) {
            val name = listOf(line.medicine, line.strength).filter { it.isNotBlank() }.joinToString(" ")
            when {
                name.isNotBlank() && line.medicine.isNotBlank() -> {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                }

                showMissing || !line.isMarked(LineField.Medicine) -> {
                    Text(
                        stringResource(R.string.health_name_missing),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (showMissing) toneColors(Tone.Danger).content else check.content,
                    )
                }

                else -> {
                    Text(
                        stringResource(R.string.health_name_unclear),
                        style = MaterialTheme.typography.titleMedium,
                        color = check.content,
                    )
                }
            }
            val summary = lineSummary(line)
            if (summary.isNotBlank()) {
                Text(summary, style = MaterialTheme.typography.bodyMedium)
            }
            if (onEdit != null) {
                line.asWritten?.let {
                    Text(
                        stringResource(R.string.health_line_as_written, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (marked) {
                Text(
                    stringResource(R.string.health_unclear),
                    style = MaterialTheme.typography.bodySmall,
                    color = check.content,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            val restricted = line.reorder == Reorder.Restricted
            if (marked || restricted) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    if (marked) {
                        StatusChip(stringResource(R.string.health_chip_unclear), Tone.Check, icon = HealthIcons.Warning)
                    }
                    if (restricted) {
                        StatusChip(
                            stringResource(R.string.health_chip_restricted),
                            Tone.Neutral,
                            icon = HealthIcons.Lock,
                        )
                    }
                }
            }
        }
        if (onEdit != null) {
            Icon(
                HealthIcons.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).size(18.dp),
            )
        }
    }
}

@Composable
private fun NumberBadge(
    number: Int,
    tone: Tone,
) {
    val c = toneColors(tone)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    if (tone ==
                        Tone.Neutral
                    ) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        c.container
                    },
                ),
    ) {
        Text(
            number.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = if (tone == Tone.Neutral) MaterialTheme.colorScheme.onSurface else c.content,
        )
    }
}

/** "1 tablet · morning, night · before food · 10 days", from whatever the line has. */
@Composable
private fun lineSummary(line: EditableLine): String {
    val parts =
        listOfNotNull(
            line.dose.takeIf { it.isNotBlank() },
            frequencyInWords(line.frequency),
            line.timing?.let { t -> stringResource(TIMINGS.first { it.first == t }.second) },
            line.durationDays.toIntOrNull()?.let { pluralStringResource(R.plurals.health_days, it, it) },
        )
    return parts.joinToString(stringResource(R.string.health_line_summary_sep))
}

/**
 * "1-0-1" as "morning, night". Anything else (two tablets at once, halves, free text) is shown exactly as written,
 * so nothing is rounded or guessed.
 */
@Composable
private fun frequencyInWords(frequency: String): String? {
    val value = frequency.trim()
    if (value.isEmpty()) return null
    if (value.equals(SOS, ignoreCase = true)) return stringResource(R.string.health_frequency_sos)
    val slots = value.split('-')
    if (slots.size != SLOTS || slots.any { it != "0" && it != "1" } || slots.all { it == "0" }) return value
    val words =
        listOf(R.string.health_freq_morning, R.string.health_freq_afternoon, R.string.health_freq_night)
            .filterIndexed { i, _ -> slots[i] == "1" }
            .map { stringResource(it) }
    return words.joinToString(stringResource(R.string.health_freq_list_sep))
}

private const val SLOTS = 3
private const val SOS = "sos"

private val TIMINGS =
    listOf(
        Timing.BeforeFood to R.string.health_timing_before,
        Timing.AfterFood to R.string.health_timing_after,
        Timing.Any to R.string.health_timing_any,
    )

/**
 * Fixing one line. The fields are plain text fields, so the keyboard's microphone works in each. A field Pambi could
 * not read starts empty and is marked amber; the app never fills it in. Changes show in the list at once, and
 * nothing is saved until the user confirms the whole list.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LineSheet(
    number: Int,
    line: EditableLine,
    showMissing: Boolean,
    actions: RxActions,
) {
    ModalBottomSheet(
        onDismissRequest = actions.onEditDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.health_line_title, number),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            line.asWritten?.let {
                Text(
                    stringResource(R.string.health_line_as_written, it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (line.needsCheck) {
                QuietNote(stringResource(R.string.health_unclear), icon = HealthIcons.Warning, tone = Tone.Check)
            }
            if (line.reorder == Reorder.Restricted) {
                QuietNote(stringResource(R.string.health_restricted), icon = HealthIcons.Lock)
            }
            Field(
                R.string.health_field_medicine,
                line.medicine,
                unclear = line.isMarked(LineField.Medicine),
                missing = showMissing && line.medicine.isBlank(),
                capitalization = KeyboardCapitalization.Words,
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
            val timingMarked = line.isMarked(LineField.Timing)
            Text(
                if (timingMarked) {
                    stringResource(R.string.health_unclear_field, stringResource(R.string.health_timing))
                } else {
                    stringResource(R.string.health_timing)
                },
                style = MaterialTheme.typography.labelLarge,
                color =
                    if (timingMarked) {
                        toneColors(
                            Tone.Check,
                        ).content
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TIMINGS.forEach { (timing, label) ->
                    FilterChip(
                        selected = line.timing == timing,
                        onClick = {
                            actions.onLineChanged(
                                line.key,
                                LineChange.TimingOf(if (line.timing == timing) null else timing),
                            )
                        },
                        label = { Text(stringResource(label), style = MaterialTheme.typography.bodyLarge) },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                TextButton(
                    onClick = { actions.onRemoveLine(line.key) },
                    colors = ButtonDefaults.textButtonColors(contentColor = toneColors(Tone.Danger).content),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(HealthIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.health_remove_line, number),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = actions.onEditDone, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.health_edit_done))
                }
            }
        }
    }
}

@Composable
private fun Field(
    label: Int,
    value: String,
    unclear: Boolean,
    missing: Boolean = false,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    keyboard: KeyboardType = KeyboardType.Text,
    hint: Int? = null,
    onChange: (String) -> Unit,
) {
    val amber = toneColors(Tone.Check).content
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        placeholder = hint?.let { { Text(stringResource(it)) } },
        isError = missing,
        supportingText =
            when {
                missing -> {
                    { Text(stringResource(R.string.health_name_missing)) }
                }

                unclear -> {
                    { Text(stringResource(R.string.health_unclear_field, stringResource(label)), color = amber) }
                }

                else -> {
                    null
                }
            },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        textStyle = MaterialTheme.typography.titleMedium,
        colors =
            if (unclear && !missing) {
                OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = amber,
                    unfocusedLabelColor = amber,
                    focusedBorderColor = amber,
                    focusedLabelColor = amber,
                )
            } else {
                OutlinedTextFieldDefaults.colors()
            },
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
                ?.atZone(ZoneId.systemDefault())
                ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 16.dp),
        ) {
            SoftIcon(HealthIcons.Check, tone = Tone.Done, size = 28.dp)
            Text(
                on?.let { stringResource(R.string.health_confirmed_on, it) }
                    ?: stringResource(R.string.health_rx_confirmed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
    item(key = "speech") { ReadAloud(state.speech, actions) }
    item(key = "lines-head") {
        SectionLabel(stringResource(R.string.health_medicines_section), Modifier.padding(top = 16.dp))
    }
    item(key = "lines") {
        RowGroup(Modifier.padding(top = 4.dp)) {
            state.lines.forEachIndexed { index, line ->
                LineRow(index + 1, line)
                if (index != state.lines.lastIndex) RowDivider(startIndent = 56.dp)
            }
        }
    }
    item(key = "order-note") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 16.dp)) {
            if (state.lines.any { it.reorder == Reorder.Restricted }) {
                QuietNote(stringResource(R.string.health_restricted), icon = HealthIcons.Lock)
            }
            if (state.canReorder) {
                QuietNote(stringResource(R.string.health_order_note), icon = HealthIcons.Cart)
            } else {
                QuietNote(stringResource(R.string.health_order_none), icon = HealthIcons.Lock)
            }
        }
    }
    item(key = "more") {
        Column(modifier = Modifier.padding(top = 16.dp)) {
            TextButton(onClick = actions.onChangeLines, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(HealthIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.health_change_lines), modifier = Modifier.padding(start = 8.dp))
            }
            TextButton(
                onClick = actions.onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = toneColors(Tone.Danger).content),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(HealthIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.health_delete_rx), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
    item(key = "not-doctor") {
        QuietNote(stringResource(R.string.health_not_doctor), modifier = Modifier.padding(top = 12.dp))
    }
}

/** Set reminders is the one filled action; ordering again is tonal. Pambi stops before payment either way. */
@Composable
private fun ConfirmedActions(
    state: PrescriptionUiState,
    actions: RxActions,
) {
    BottomActions {
        Button(
            onClick = actions.onSetReminders,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Icon(HealthIcons.Alarm, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.health_set_reminders), modifier = Modifier.padding(start = 8.dp))
        }
        if (state.canReorder) {
            FilledTonalButton(
                onClick = actions.onOrder,
                enabled = !state.ordering,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(HealthIcons.Cart, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.health_order), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/**
 * Read aloud: one row with a play button. While Pambi speaks, the words appear below and the part being spoken is
 * highlighted, so the user can follow along (or read, when the phone cannot play the sound).
 */
@Composable
private fun ReadAloud(
    speech: SpeechState,
    actions: RxActions,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.animateContentSize(tween(MOTION_MS)).padding(16.dp)) {
            val live = speech is SpeechState.Loading || (speech is SpeechState.Speaking && speech.current != null)
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftIcon(
                    HealthIcons.Speaker,
                    tone = Tone.Accent,
                    size = 44.dp,
                    modifier = if (live) Modifier.alpha(pulseAlpha()) else Modifier,
                )
                Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        stringResource(R.string.health_read_aloud),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    val (sub, tone) =
                        when (speech) {
                            SpeechState.Idle -> {
                                stringResource(R.string.health_read_aloud_sub) to Tone.Neutral
                            }

                            SpeechState.Loading -> {
                                stringResource(R.string.health_reading_aloud) to Tone.Neutral
                            }

                            is SpeechState.Failed -> {
                                stringResource(speech.error.messageRes()) to Tone.Danger
                            }

                            is SpeechState.Speaking -> {
                                if (speech.silent) {
                                    stringResource(R.string.health_error_speech_off) to Tone.Check
                                } else if (speech.current != null) {
                                    stringResource(R.string.health_speaking_now) to Tone.Accent
                                } else {
                                    stringResource(R.string.health_read_aloud_sub) to Tone.Neutral
                                }
                            }
                        }
                    Text(
                        sub,
                        style = MaterialTheme.typography.bodyMedium,
                        color = toneColors(tone).content,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                when (speech) {
                    SpeechState.Idle -> {
                        SpeechButton(HealthIcons.Play, R.string.health_read_aloud, actions.onReadAloud)
                    }

                    SpeechState.Loading -> {
                        Spacer(Modifier.width(48.dp))
                    }

                    is SpeechState.Failed -> {
                        SpeechButton(HealthIcons.Replay, R.string.health_retry, actions.onReadAloud)
                    }

                    is SpeechState.Speaking -> {
                        if (speech.current != null) {
                            SpeechButton(HealthIcons.Stop, R.string.health_stop, actions.onStop)
                        } else {
                            SpeechButton(HealthIcons.Replay, R.string.health_replay, actions.onReplay)
                        }
                    }
                }
            }
            if (speech is SpeechState.Speaking) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    speech.parts.forEachIndexed { index, part -> SpokenPart(part.text, index == speech.current) }
                }
            }
        }
    }
}

@Composable
private fun SpokenPart(
    text: String,
    now: Boolean,
) {
    val accent = toneColors(Tone.Accent)
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (now) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .then(if (now) Modifier.background(accent.container) else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .then(if (now) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
    )
}

@Composable
private fun SpeechButton(
    icon: ImageVector,
    label: Int,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = stringResource(label), modifier = Modifier.size(22.dp))
    }
}
