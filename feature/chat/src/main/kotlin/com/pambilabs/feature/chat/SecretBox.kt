package com.pambilabs.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.secret.SecretKind
import com.pambilabs.core.designsystem.secretSurfacePolicy

/**
 * Shows the secure box whenever a task waits for a one-time code or a site login, on any screen. The window
 * is secure (no screenshots or screen recording), and what is typed goes straight to the task.
 */
@Composable
fun SecretBoxHost(viewModel: SecretViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (state.request == null) return
    // Just in time, with the reason on screen: notifications bring the user back for the next code.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val context = LocalContext.current
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        LaunchedEffect(Unit) {
            val granted =
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            if (!granted) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    SecretBox(
        state = state,
        onCode = viewModel::onCodeChanged,
        onUsername = viewModel::onUsernameChanged,
        onPassword = viewModel::onPasswordChanged,
        onSend = viewModel::onSend,
        onDismiss = viewModel::onDismiss,
    )
}

@Composable
internal fun SecretBox(
    state: SecretUiState,
    onCode: (String) -> Unit,
    onUsername: (String) -> Unit,
    onPassword: (String) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    val request = state.request ?: return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = secretSurfacePolicy(), dismissOnClickOutside = false),
    ) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        if (request.kind == SecretKind.Otp) R.string.secret_otp_title else R.string.secret_login_title,
                        request.host,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(request.text, style = MaterialTheme.typography.bodyMedium)
                when (request.kind) {
                    SecretKind.Otp -> {
                        OutlinedTextField(
                            value = state.code,
                            onValueChange = onCode,
                            label = { Text(stringResource(R.string.secret_otp_label)) },
                            singleLine = true,
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType = KeyboardType.NumberPassword,
                                    imeAction = ImeAction.Done,
                                ),
                            keyboardActions = KeyboardActions(onDone = { onSend() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    SecretKind.Login -> {
                        OutlinedTextField(
                            value = state.username,
                            onValueChange = onUsername,
                            label = { Text(stringResource(R.string.secret_username_label)) },
                            singleLine = true,
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next,
                                ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.password,
                            onValueChange = onPassword,
                            label = { Text(stringResource(R.string.secret_password_label)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                ),
                            keyboardActions = KeyboardActions(onDone = { onSend() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Text(
                    stringResource(
                        if (request.kind ==
                            SecretKind.Otp
                        ) {
                            R.string.secret_otp_privacy
                        } else {
                            R.string.secret_login_privacy
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.problem?.let {
                    Text(
                        stringResource(it.message()),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.secret_not_now))
                    }
                    Button(onClick = onSend, enabled = state.canSend, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.secret_send))
                    }
                }
            }
        }
    }
}

private fun SecretProblem.message(): Int =
    when (this) {
        SecretProblem.BadCode -> R.string.secret_problem_code
        SecretProblem.Incomplete -> R.string.secret_problem_incomplete
        SecretProblem.Rejected -> R.string.secret_problem_rejected
        SecretProblem.Offline -> R.string.secret_problem_offline
    }
