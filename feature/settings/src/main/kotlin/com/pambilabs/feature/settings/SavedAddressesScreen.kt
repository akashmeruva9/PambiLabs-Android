package com.pambilabs.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.account.SavedPlace

@Composable
fun SavedAddressesRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SavedAddressesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val defaultLabel = stringResource(R.string.addresses_label_default)
    // Saving with "I'm at this address now" needs the location; the user is asked then, with the screen's own
    // wording above the checkbox, and the address is saved whatever the answer.
    val askForLocation =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.onSave() }
    // Opening the form asks for the location (if not yet allowed) and then fills in what it can from it.
    val askThenPrefill =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.prefillFromLocation()
        }
    SavedAddressesScreen(
        state = state,
        onBack = onBack,
        onAdd = {
            viewModel.onAddClicked(defaultLabel)
            val granted =
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.prefillFromLocation()
            } else {
                askThenPrefill.launch(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
                )
            }
        },
        onRemove = viewModel::onRemoveClicked,
        onRetry = viewModel::load,
        onFormDismissed = viewModel::onFormDismissed,
        onLabelChanged = viewModel::onLabelChanged,
        onLineChanged = viewModel::onLineChanged,
        onCityChanged = viewModel::onCityChanged,
        onPincodeChanged = viewModel::onPincodeChanged,
        onPinHereChanged = viewModel::onPinHereChanged,
        onSave = {
            val granted =
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            if (state.form?.pinHere == true && !granted) {
                askForLocation.launch(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
                )
            } else {
                viewModel.onSave()
            }
        },
        modifier = modifier,
    )
    state.removing?.let { place ->
        AlertDialog(
            onDismissRequest = viewModel::onRemoveDismissed,
            title = { Text(stringResource(R.string.addresses_remove_title)) },
            text = { Text(stringResource(R.string.addresses_remove_body, place.label)) },
            confirmButton = {
                TextButton(onClick = viewModel::onRemoveConfirmed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.addresses_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onRemoveDismissed, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.settings_cancel))
                }
            },
        )
    }
}

@Composable
internal fun SavedAddressesScreen(
    state: SavedAddressesUiState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (SavedPlace) -> Unit,
    onRetry: () -> Unit,
    onFormDismissed: () -> Unit,
    onLabelChanged: (String) -> Unit,
    onLineChanged: (String) -> Unit,
    onCityChanged: (String) -> Unit,
    onPincodeChanged: (String) -> Unit,
    onPinHereChanged: (Boolean) -> Unit,
    onSave: () -> Unit,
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
        Text(text = stringResource(R.string.addresses_title), style = MaterialTheme.typography.headlineMedium)
        Text(text = stringResource(R.string.addresses_intro), style = MaterialTheme.typography.bodyLarge)
        when {
            state.isLoading && state.places.isEmpty() -> {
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

            state.places.isEmpty() -> {
                Text(text = stringResource(R.string.addresses_empty), style = MaterialTheme.typography.bodyLarge)
            }

            else -> {
                state.places.forEach { PlaceCard(it, onRemove) }
            }
        }
        val form = state.form
        if (form == null) {
            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(R.string.addresses_add))
            }
        } else {
            AddressFormView(
                form,
                onFormDismissed,
                onLabelChanged,
                onLineChanged,
                onCityChanged,
                onPincodeChanged,
                onPinHereChanged,
                onSave,
            )
        }
    }
}

@Composable
private fun PlaceCard(
    place: SavedPlace,
    onRemove: (SavedPlace) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = place.label, style = MaterialTheme.typography.titleMedium)
            Text(text = "${place.line}, ${place.city} ${place.pincode}", style = MaterialTheme.typography.bodyMedium)
            if (place.pinned) {
                Text(
                    text = stringResource(R.string.addresses_pinned),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { onRemove(place) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.addresses_remove), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun AddressFormView(
    form: AddressForm,
    onDismiss: () -> Unit,
    onLabelChanged: (String) -> Unit,
    onLineChanged: (String) -> Unit,
    onCityChanged: (String) -> Unit,
    onPincodeChanged: (String) -> Unit,
    onPinHereChanged: (Boolean) -> Unit,
    onSave: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.addresses_form_title), style = MaterialTheme.typography.titleLarge)
        PrefillNote(form)
        Field(form.label, onLabelChanged, R.string.addresses_label, KeyboardCapitalization.Words)
        Field(
            form.line,
            onLineChanged,
            R.string.addresses_line,
            KeyboardCapitalization.Words,
            hint = ContentType.AddressStreet,
            singleLine = false,
        )
        Field(
            form.city,
            onCityChanged,
            R.string.addresses_city,
            KeyboardCapitalization.Words,
            hint = ContentType.AddressLocality,
        )
        Field(
            form.pincode,
            onPincodeChanged,
            R.string.addresses_pincode,
            keyboardType = KeyboardType.Number,
            hint = ContentType.PostalCode,
            isError = form.pincode.length == AddressForm.PINCODE_LENGTH && !form.pincodeValid,
            last = true,
            onDone = onSave,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(value = form.pinHere, role = Role.Checkbox, onValueChange = onPinHereChanged),
        ) {
            Checkbox(checked = form.pinHere, onCheckedChange = null)
            Text(
                text = stringResource(R.string.addresses_pin_here),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        form.error?.let {
            Text(
                text = stringResource(it.messageRes()),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Button(
            onClick = onSave,
            enabled = form.canSave,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            if (form.isSaving) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.addresses_save))
        }
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.settings_cancel))
        }
    }
}

@Composable
private fun PrefillNote(form: AddressForm) {
    when {
        form.isPrefilling -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(end = 12.dp).heightIn(max = 20.dp),
                    strokeWidth = 2.dp,
                )
                Text(text = stringResource(R.string.addresses_prefilling), style = MaterialTheme.typography.bodyMedium)
            }
        }

        form.prefill == Prefill.Filled -> {
            Text(
                text = stringResource(R.string.addresses_prefilled),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        form.prefill == Prefill.NotFound -> {
            Text(
                text = stringResource(R.string.addresses_prefill_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    keyboardType: KeyboardType = KeyboardType.Text,
    hint: ContentType? = null,
    singleLine: Boolean = true,
    isError: Boolean = false,
    last: Boolean = false,
    onDone: () -> Unit = {},
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 3,
        isError = isError,
        keyboardOptions =
            KeyboardOptions(
                capitalization = capitalization,
                keyboardType = keyboardType,
                imeAction = if (last) ImeAction.Done else ImeAction.Next,
            ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier =
            Modifier
                .fillMaxWidth()
                .let { if (hint != null) it.semantics { contentType = hint } else it },
    )
}
