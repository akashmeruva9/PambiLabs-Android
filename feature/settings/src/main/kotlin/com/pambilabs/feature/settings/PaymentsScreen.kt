package com.pambilabs.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.account.SavedUpi
import com.pambilabs.core.data.account.UpiApp

@Composable
fun PaymentsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PaymentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PaymentsScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::load,
        onAppChosen = viewModel::onAppChosen,
        onUpiIdChanged = viewModel::onUpiIdChanged,
        onUpiIdDone = viewModel::onUpiIdDone,
        onSave = viewModel::onSave,
        onChange = viewModel::onChange,
        onCancelEdit = viewModel::onCancelEdit,
        onRemove = viewModel::onRemoveClicked,
        onRemoveConfirmed = viewModel::onRemoveConfirmed,
        onRemoveDismissed = viewModel::onRemoveDismissed,
        modifier = modifier,
    )
}

@StringRes
internal fun UpiApp.nameRes(): Int =
    when (this) {
        UpiApp.PhonePe -> R.string.payments_app_phonepe
        UpiApp.GooglePay -> R.string.payments_app_gpay
        UpiApp.Paytm -> R.string.payments_app_paytm
        UpiApp.Bhim -> R.string.payments_app_bhim
        UpiApp.Other -> R.string.payments_app_other
    }

@Composable
internal fun PaymentsScreen(
    state: PaymentsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onAppChosen: (UpiApp) -> Unit,
    onUpiIdChanged: (String) -> Unit,
    onUpiIdDone: () -> Unit,
    onSave: () -> Unit,
    onChange: () -> Unit,
    onCancelEdit: () -> Unit,
    onRemove: () -> Unit,
    onRemoveConfirmed: () -> Unit,
    onRemoveDismissed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.addresses_back))
            }
        }
        Text(text = stringResource(R.string.payments_title), style = MaterialTheme.typography.headlineMedium)
        Text(text = stringResource(R.string.payments_intro), style = MaterialTheme.typography.bodyLarge)
        HowItWorks()
        when {
            state.isLoading -> {
                CircularProgressIndicator(modifier = Modifier.padding(16.dp))
            }

            state.loadError != null -> {
                Text(
                    text = stringResource(state.loadError.messageRes()),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.addresses_retry))
                }
            }

            state.editing -> {
                UpiForm(state, onAppChosen, onUpiIdChanged, onUpiIdDone, onSave, onCancelEdit)
            }

            state.saved != null -> {
                SavedUpiCard(state.saved, onChange, onRemove)
            }
        }
        state.saveError?.let {
            Text(
                text = stringResource(it.messageRes()),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    if (state.confirmingRemove) {
        AlertDialog(
            onDismissRequest = onRemoveDismissed,
            title = { Text(stringResource(R.string.payments_remove_title)) },
            text = { Text(stringResource(R.string.payments_remove_body)) },
            confirmButton = {
                TextButton(onClick = onRemoveConfirmed) { Text(stringResource(R.string.addresses_remove)) }
            },
            dismissButton = {
                TextButton(onClick = onRemoveDismissed) { Text(stringResource(R.string.payments_cancel)) }
            },
        )
    }
}

@Composable
private fun HowItWorks() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.payments_how_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.payments_how_1), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.payments_how_2), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.payments_how_3), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpiForm(
    state: PaymentsUiState,
    onAppChosen: (UpiApp) -> Unit,
    onUpiIdChanged: (String) -> Unit,
    onUpiIdDone: () -> Unit,
    onSave: () -> Unit,
    onCancelEdit: () -> Unit,
) {
    Text(stringResource(R.string.payments_which_app), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UpiApp.entries.forEach { app ->
            FilterChip(
                selected = state.app == app,
                onClick = { onAppChosen(app) },
                label = { Text(stringResource(app.nameRes())) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
    OutlinedTextField(
        value = state.upiId,
        onValueChange = onUpiIdChanged,
        label = { Text(stringResource(R.string.payments_upi_label)) },
        placeholder = {
            val handle = state.app.usualHandle.ifEmpty { "bank" }
            Text(stringResource(R.string.payments_upi_placeholder, handle))
        },
        supportingText = {
            if (state.showFormatError) {
                Text(stringResource(R.string.payments_upi_invalid))
            } else {
                Text(stringResource(R.string.payments_find_it, stringResource(state.app.nameRes())))
            }
        },
        isError = state.showFormatError,
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = KeyboardType.Email,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
        keyboardActions = KeyboardActions(onDone = { onUpiIdDone() }),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = onSave,
        enabled = !state.isSaving,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Text(stringResource(if (state.isSaving) R.string.payments_saving else R.string.payments_save))
    }
    if (state.saved != null) {
        TextButton(onClick = onCancelEdit, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.payments_cancel))
        }
    }
}

@Composable
private fun SavedUpiCard(
    saved: SavedUpi,
    onChange: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(saved.masked, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.payments_saved_for, stringResource(saved.app.nameRes())),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onChange, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.payments_change))
                }
                TextButton(onClick = onRemove, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.addresses_remove))
                }
            }
        }
    }
}
