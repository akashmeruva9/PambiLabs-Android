package com.pambilabs.feature.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.designsystem.SecureWindowEffect

@Composable
fun OtpRoute(
    onVerified: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OtpViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.verified) {
        if (state.verified) onVerified()
    }
    SecureWindowEffect()
    OtpScreen(
        state = state,
        onCodeChanged = viewModel::onCodeChanged,
        onResend = viewModel::onResend,
        modifier = modifier,
    )
}

@Composable
internal fun OtpScreen(
    state: OtpUiState,
    onCodeChanged: (String) -> Unit,
    onResend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = stringResource(R.string.onboarding_otp_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = stringResource(R.string.onboarding_otp_subtitle, state.maskedPhone),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        OutlinedTextField(
            value = state.code,
            onValueChange = onCodeChanged,
            label = { Text(stringResource(R.string.onboarding_otp_label)) },
            singleLine = true,
            enabled = !state.isVerifying,
            isError = state.error != null,
            supportingText = state.error?.let { error -> { Text(stringResource(error.messageRes())) } },
            textStyle =
                MaterialTheme.typography.headlineMedium.copy(
                    textAlign = TextAlign.Center,
                    letterSpacing = 8.sp,
                ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .semantics { contentType = ContentType.SmsOtpCode },
        )
        if (state.isVerifying) {
            CircularProgressIndicator(modifier = Modifier.padding(top = 16.dp))
            Text(
                text = stringResource(R.string.onboarding_otp_verifying),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        TextButton(
            onClick = onResend,
            enabled = state.canResend,
            modifier = Modifier.heightIn(min = 48.dp).padding(top = 8.dp),
        ) {
            Text(
                if (state.secondsUntilResend > 0) {
                    pluralStringResource(
                        R.plurals.onboarding_otp_resend_in,
                        state.secondsUntilResend,
                        state.secondsUntilResend,
                    )
                } else {
                    stringResource(R.string.onboarding_otp_resend)
                },
            )
        }
    }
}
