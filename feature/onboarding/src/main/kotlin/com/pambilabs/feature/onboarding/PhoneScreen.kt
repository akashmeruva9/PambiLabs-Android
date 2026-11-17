package com.pambilabs.feature.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun PhoneRoute(
    onCodeSent: (OtpDestination) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PhoneViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.sentChallenge) {
        state.sentChallenge?.let {
            onCodeSent(OtpDestination(it.id, it.maskedPhone, it.resendAfterSeconds))
            viewModel.onNavigated()
        }
    }
    PhoneScreen(
        state = state,
        onInputChanged = viewModel::onInputChanged,
        onContinue = viewModel::onContinue,
        modifier = modifier,
    )
}

@Composable
internal fun PhoneScreen(
    state: PhoneUiState,
    onInputChanged: (String) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = stringResource(R.string.onboarding_phone_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = stringResource(R.string.onboarding_phone_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        OutlinedTextField(
            value = state.input,
            onValueChange = onInputChanged,
            label = { Text(stringResource(R.string.onboarding_phone_label)) },
            prefix = { Text(stringResource(R.string.onboarding_phone_country_prefix)) },
            singleLine = true,
            isError = state.error != null,
            supportingText = state.error?.let { error -> { Text(stringResource(error.messageRes())) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (state.canContinue) onContinue() }),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics { contentType = ContentType.PhoneNumber },
        )
        Text(
            text = stringResource(R.string.onboarding_phone_privacy_note),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        Button(
            onClick = onContinue,
            enabled = state.canContinue,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 24.dp),
        ) {
            if (state.isSending) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.onboarding_phone_sending))
            } else {
                Text(stringResource(R.string.onboarding_phone_continue))
            }
        }
    }
}
