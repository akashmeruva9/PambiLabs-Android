package com.pambilabs.feature.vault

import android.content.ActivityNotFoundException
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.connections.ConnectionLimits
import com.pambilabs.core.designsystem.SecureWindowEffect
import com.pambilabs.core.security.BiometricResult
import kotlinx.coroutines.launch

@Composable
fun VaultRoute(
    modifier: Modifier = Modifier,
    onOpenBills: () -> Unit = {},
    viewModel: VaultViewModel = hiltViewModel(),
    connectionsViewModel: ConnectionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val connections by connectionsViewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val promptTitle = stringResource(R.string.vault_confirm_title)
    val promptSubtitle = stringResource(R.string.vault_confirm_subtitle)

    // The list shows only site names and statuses ("Session saved"), never a username or password, so it can be
    // screenshotted and screen-recorded. While a login, password or document form is open the window is blocked (the
    // forms' own sheets and dialogs are also SecureFlagPolicy.SecureOn).
    if (connections.loginForm != null || connections.secretForm != null || connections.fileForm != null) {
        SecureWindowEffect()
    }
    // Read the lists each time the tab is shown or the app comes back to it.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { connectionsViewModel.refresh() }

    // The document is read only when the user taps Upload, and never copied.
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) connectionsViewModel.onFilePicked(uri.toString())
        }

    // Saving to the vault is confirmed with the phone's biometrics or screen lock first.
    fun confirmed(save: () -> Unit): () -> Unit =
        {
            activity?.let { scope.launch { if (viewModel.confirm(it, promptTitle, promptSubtitle)) save() } }
        }

    // A provider's sign-in page (Google) opens in a browser tab, never in a WebView: the user signs in on the
    // provider's own page and Pambi never sees the password. The list is read again when the app comes back.
    val authUrl = connections.authUrl
    LaunchedEffect(authUrl) {
        val url = authUrl ?: return@LaunchedEffect
        val context = activity ?: return@LaunchedEffect
        try {
            CustomTabsIntent
                .Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, url.toUri())
            connectionsViewModel.onAuthPageOpened()
        } catch (_: ActivityNotFoundException) {
            connectionsViewModel.onAuthPageFailed()
        }
    }

    val actions =
        remember(connectionsViewModel, activity, onOpenBills) {
            val base = ConnectionsActions.from(connectionsViewModel)
            base.copy(
                onOpenBills = onOpenBills,
                onLoginSave = confirmed(connectionsViewModel::onLoginSave),
                // What is missing is shown before the prompt, so the user never confirms a save that can't happen.
                onSecretSave = {
                    if (connectionsViewModel.checkSecretForm()) confirmed(connectionsViewModel::onSecretSave)()
                },
                onFileSave = confirmed(connectionsViewModel::onFileSave),
            )
        }

    ConnectionsScreen(
        state = connections,
        actions = actions,
        onPickFile = {
            try {
                picker.launch(ConnectionLimits.FILE_TYPES.toTypedArray())
            } catch (_: ActivityNotFoundException) {
                connectionsViewModel.onPickerUnavailable()
            }
        },
        modifier = modifier,
    )

    state.problem?.let { problem ->
        AlertDialog(
            onDismissRequest = viewModel::onProblemShown,
            text = { Text(stringResource(problem.messageRes())) },
            confirmButton = {
                TextButton(onClick = viewModel::onProblemShown) { Text(stringResource(R.string.vault_problem_ok)) }
            },
        )
    }
}

private fun BiometricResult.messageRes(): Int =
    when (this) {
        BiometricResult.Unavailable -> R.string.vault_problem_unavailable
        BiometricResult.LockedOut -> R.string.vault_problem_locked_out
        else -> R.string.vault_problem_error
    }
