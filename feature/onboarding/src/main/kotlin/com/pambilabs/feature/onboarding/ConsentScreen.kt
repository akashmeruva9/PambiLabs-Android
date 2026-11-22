package com.pambilabs.feature.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.account.ConsentType

@Composable
fun ConsentRoute(
    onCompleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConsentViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.completed) {
        if (state.completed) onCompleted()
    }
    ConsentScreen(
        state = state,
        onConsentToggled = viewModel::onConsentToggled,
        onContinue = viewModel::onContinue,
        modifier = modifier,
    )
}

@Composable
internal fun ConsentScreen(
    state: ConsentUiState,
    onConsentToggled: (ConsentType, Boolean) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_consent_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 24.dp),
            )
            Text(
                text = stringResource(R.string.onboarding_consent_subtitle),
                style = MaterialTheme.typography.bodyLarge,
            )
            ConsentRow(
                text = R.string.onboarding_consent_terms,
                checked = ConsentType.TermsAndPrivacy in state.granted,
                onCheckedChange = { onConsentToggled(ConsentType.TermsAndPrivacy, it) },
            )
            Row {
                TextButton(onClick = { uriHandler.openUri(state.termsUrl) }, Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.onboarding_consent_read_terms))
                }
                TextButton(onClick = { uriHandler.openUri(state.privacyUrl) }, Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.onboarding_consent_read_privacy))
                }
            }
            ConsentRow(
                text = R.string.onboarding_consent_store_profile,
                checked = ConsentType.StoreProfileForTasks in state.granted,
                onCheckedChange = { onConsentToggled(ConsentType.StoreProfileForTasks, it) },
            )
            ConsentRow(
                text = R.string.onboarding_consent_age,
                checked = ConsentType.AgeOver18 in state.granted,
                onCheckedChange = { onConsentToggled(ConsentType.AgeOver18, it) },
            )
            Text(
                text = stringResource(R.string.onboarding_consent_control_note),
                style = MaterialTheme.typography.bodyMedium,
            )
            state.error?.let {
                Text(
                    text = stringResource(it.messageRes()),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Button(
            onClick = onContinue,
            enabled = state.canContinue,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp), strokeWidth = 2.dp)
            }
            Text(stringResource(R.string.onboarding_consent_agree))
        }
    }
}

@Composable
private fun ConsentRow(
    @StringRes text: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(
            text = stringResource(text),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}
