package com.pambilabs.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.i18n.SupportedLanguage

@Composable
fun LanguageRoute(
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LanguageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LanguageScreen(
        state = state,
        onLanguageSelected = viewModel::onLanguageSelected,
        onContinue = onContinue,
        modifier = modifier,
    )
}

@Composable
internal fun LanguageScreen(
    state: LanguageUiState,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = stringResource(R.string.onboarding_language_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = stringResource(R.string.onboarding_language_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(state.languages, key = { it.tag }) { language ->
                LanguageRow(
                    language = language,
                    selected = language == state.selected,
                    onClick = { onLanguageSelected(language) },
                )
            }
        }
        Button(
            onClick = onContinue,
            enabled = state.canContinue,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
        ) {
            Text(stringResource(R.string.onboarding_language_continue))
        }
    }
}

@Composable
private fun LanguageRow(
    language: SupportedLanguage,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val stateText =
        stringResource(
            if (selected) {
                R.string.onboarding_language_selected_state
            } else {
                R.string.onboarding_language_not_selected_state
            },
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics { stateDescription = stateText },
    ) {
        RadioButton(selected = selected, onClick = null)
        // The span tags the text with its own language so TalkBack reads it with the right voice.
        Text(
            text =
                AnnotatedString(
                    language.nativeName,
                    SpanStyle(localeList = LocaleList(language.tag)),
                ),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}
