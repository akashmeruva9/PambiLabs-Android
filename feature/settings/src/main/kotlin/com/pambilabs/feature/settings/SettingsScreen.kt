package com.pambilabs.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.i18n.SupportedLanguage

@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    SettingsScreen(
        state = state,
        onLanguageClick = viewModel::onLanguageRowClicked,
        onOpenLink = uriHandler::openUri,
        modifier = modifier,
    )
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
    onLanguageClick: () -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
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
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
