package com.pambilabs.feature.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.core.i18n.SupportedLanguage

@Composable
fun SettingsRoute(
    onOpenAddresses: () -> Unit,
    onOpenBubble: () -> Unit,
    onOpenFamily: () -> Unit,
    modifier: Modifier = Modifier,
    /** In simple mode Settings has a plain Back button (there is no tab bar). */
    onBack: (() -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    // The location permission can be changed in the phone's settings, so look again whenever the user comes back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val openPhoneSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )
    }
    val askForLocation =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            viewModel.refresh()
            // Refused for good, the system shows no dialog any more: the phone's own settings are the only way.
            if (granted.values.none { it }) openPhoneSettings()
        }
    SettingsScreen(
        state = state,
        onNameClick = viewModel::onNameRowClicked,
        onAddressesClick = onOpenAddresses,
        onBubbleClick = onOpenBubble,
        onLocationClick = {
            if (state.locationOn) {
                openPhoneSettings()
            } else {
                askForLocation.launch(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
                )
            }
        },
        onSpeakRepliesChange = viewModel::onSpeakRepliesChanged,
        onLanguageClick = viewModel::onLanguageRowClicked,
        onOpenLink = uriHandler::openUri,
        onOpenFamily = onOpenFamily,
        onSimpleModeChange = viewModel::onSimpleModeChanged,
        onTextSizeClick = viewModel::onTextSizeRowClicked,
        onBack = onBack,
        modifier = modifier,
    )
    if (state.isTextSizeDialogOpen) {
        TextSizeDialog(
            selected = state.textScale,
            onSelected = viewModel::onTextSizeSelected,
            onDismiss = viewModel::onTextSizeDismissed,
        )
    }
    if (state.isNameDialogOpen) {
        NameDialog(
            state = state,
            onChanged = viewModel::onNameDraftChanged,
            onSave = viewModel::onNameSaved,
            onDismiss = viewModel::onNameDialogDismissed,
        )
    }
    if (state.isLanguageDialogOpen) {
        LanguageDialog(
            languages = state.languages,
            selected = state.language,
            onSelected = viewModel::onLanguageSelected,
            onDismiss = viewModel::onLanguageDialogDismissed,
        )
    }
}

@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    onNameClick: () -> Unit,
    onAddressesClick: () -> Unit,
    onBubbleClick: () -> Unit,
    onLocationClick: () -> Unit,
    onSpeakRepliesChange: (Boolean) -> Unit,
    onLanguageClick: () -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenFamily: () -> Unit = {},
    onSimpleModeChange: (Boolean) -> Unit = {},
    onTextSizeClick: () -> Unit = {},
    onBack: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (onBack != null) {
            TextButton(
                onClick = onBack,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 8.dp),
            ) {
                Icon(PambiIcons.Back, contentDescription = null, modifier = Modifier.size(24.dp).mirrorInRtl())
                Text(
                    stringResource(R.string.settings_back),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        SettingsRow(
            title = R.string.settings_name,
            value = state.name?.ifBlank { null } ?: stringResource(R.string.settings_name_not_set),
            onClick = onNameClick,
        )
        SettingsRow(R.string.settings_addresses, onClick = onAddressesClick)
        SettingsRow(
            title = R.string.settings_location,
            value =
                stringResource(
                    if (state.locationOn) R.string.settings_location_on else R.string.settings_location_off,
                ),
            onClick = onLocationClick,
        )
        SettingsRow(
            R.string.settings_family,
            description = stringResource(R.string.settings_family_hint),
            onClick = onOpenFamily,
        )
        SwitchRow(
            title = R.string.settings_simple_mode,
            description = R.string.settings_simple_mode_hint,
            checked = state.simpleMode,
            onCheckedChange = onSimpleModeChange,
        )
        if (state.simpleMode) {
            SettingsRow(
                title = R.string.settings_text_size,
                value = stringResource(textSizeLabel(state.textScale)),
                onClick = onTextSizeClick,
            )
        }
        if (state.uiError) {
            Text(
                text = stringResource(R.string.settings_error_network),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        SwitchRow(
            title = R.string.settings_speak_replies,
            description = R.string.settings_speak_replies_hint,
            checked = state.speakReplies,
            onCheckedChange = onSpeakRepliesChange,
        )
        SettingsRow(
            title = R.string.settings_bubble,
            value = stringResource(if (state.bubbleOn) R.string.settings_bubble_on else R.string.settings_bubble_off),
            description = stringResource(R.string.settings_bubble_hint),
            onClick = onBubbleClick,
        )
        HorizontalDivider()
        SettingsRow(
            title = R.string.settings_language,
            value = state.language?.nativeName ?: stringResource(R.string.settings_language_system),
            onClick = onLanguageClick,
        )
        HorizontalDivider()
        SettingsRow(R.string.settings_privacy, onClick = { onOpenLink(state.privacyUrl) })
        SettingsRow(R.string.settings_terms, onClick = { onOpenLink(state.termsUrl) })
        SettingsRow(R.string.settings_support, onClick = { onOpenLink(state.supportMailto) })
        HorizontalDivider()
        SettingsRow(
            title = R.string.settings_version,
            value = state.versionName,
            onClick = null,
        )
    }
}

@Composable
private fun SettingsRow(
    @StringRes title: Int,
    value: String? = null,
    description: String? = null,
    onClick: (() -> Unit)?,
) {
    val clickModifier = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(clickModifier)
                .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = if (description != null) 8.dp else 0.dp)) {
            Text(text = stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

@Composable
private fun LanguageDialog(
    languages: List<SupportedLanguage>,
    selected: SupportedLanguage?,
    onSelected: (SupportedLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                languages.forEach { language ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = language == selected,
                                    role = Role.RadioButton,
                                    onClick = { onSelected(language) },
                                ),
                    ) {
                        RadioButton(selected = language == selected, onClick = null)
                        // Tagged with its own language so TalkBack reads it with the right voice.
                        Text(
                            text =
                                AnnotatedString(
                                    language.nativeName,
                                    SpanStyle(localeList = LocaleList(language.tag)),
                                ),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_close))
            }
        },
    )
}

@StringRes
private fun textSizeLabel(scale: Float): Int =
    when {
        scale >= 1.9f -> R.string.settings_text_size_largest
        scale >= 1.5f -> R.string.settings_text_size_larger
        scale >= 1.2f -> R.string.settings_text_size_large
        else -> R.string.settings_text_size_normal
    }

@Composable
private fun TextSizeDialog(
    selected: Float,
    onSelected: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_text_size)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                SettingsViewModel.TEXT_SCALES.forEach { scale ->
                    val isSelected = textSizeLabel(scale) == textSizeLabel(selected)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { onSelected(scale) },
                                ),
                    ) {
                        RadioButton(selected = isSelected, onClick = null)
                        Text(
                            text = stringResource(textSizeLabel(scale)),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_close))
            }
        },
    )
}

@Composable
private fun SwitchRow(
    @StringRes title: Int,
    @StringRes description: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun NameDialog(
    state: SettingsUiState,
    onChanged: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_name_dialog_title)) },
        text = {
            OutlinedTextField(
                value = state.nameDraft,
                onValueChange = onChanged,
                label = { Text(stringResource(R.string.settings_name)) },
                singleLine = true,
                isError = state.nameError != null,
                supportingText = state.nameError?.let { e -> { Text(stringResource(e.messageRes())) } },
                keyboardOptions =
                    KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.PersonFullName },
            )
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled = state.nameDraft.trim().length >= SettingsViewModel.MIN_NAME && !state.isSavingName,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_cancel))
            }
        },
    )
}
