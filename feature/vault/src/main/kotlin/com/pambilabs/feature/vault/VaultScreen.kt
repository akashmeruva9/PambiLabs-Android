package com.pambilabs.feature.vault

import android.content.ActivityNotFoundException
import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
    viewModel: VaultViewModel = hiltViewModel(),
    connectionsViewModel: ConnectionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val connections by connectionsViewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val promptTitle = stringResource(R.string.vault_prompt_title)
    val promptSubtitle = stringResource(R.string.vault_prompt_subtitle)

    // Screenshots and the recents preview are blocked, and the screen locks again when the user leaves.
    SecureWindowEffect()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onAppStopped() }
    DisposableEffect(Unit) { onDispose { viewModel.lock() } }

    // Registered here, not inside the unlocked screen, so the answer still arrives after the app was in the
    // background for the picker. The document is read only when the user taps Upload, and never copied.
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val usable = viewModel.onPickerClosed(SystemClock.elapsedRealtime())
            if (usable && uri != null) connectionsViewModel.onFilePicked(uri.toString())
        }

    LaunchedEffect(state.isUnlocked) {
        if (state.isUnlocked) connectionsViewModel.refresh() else connectionsViewModel.onLocked()
    }

    if (state.isUnlocked) {
        ConnectionsScreen(
            state = connections,
            actions =
                remember(connectionsViewModel) {
                    ConnectionsActions.from(connectionsViewModel)
                },
            onPickFile = {
                viewModel.onPickerOpened(SystemClock.elapsedRealtime())
                try {
                    picker.launch(ConnectionLimits.FILE_TYPES.toTypedArray())
                } catch (_: ActivityNotFoundException) {
                    viewModel.onPickerClosed(SystemClock.elapsedRealtime())
                    connectionsViewModel.onPickerUnavailable()
                }
            },
            modifier = modifier,
        )
    } else {
        LockedVault(
            problem = state.problem,
            onUnlock = {
                activity?.let { scope.launch { viewModel.unlock(it, promptTitle, promptSubtitle) } }
            },
            modifier = modifier,
        )
    }
}

@Composable
internal fun LockedVault(
    problem: BiometricResult?,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxSize().padding(32.dp),
    ) {
        Text(text = stringResource(R.string.vault_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            text = stringResource(R.string.vault_locked_body),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(vertical = 12.dp),
        )
        problem?.let {
            Text(
                text = stringResource(it.messageRes()),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.vault_unlock))
        }
    }
}

private fun BiometricResult.messageRes(): Int =
    when (this) {
        BiometricResult.Unavailable -> R.string.vault_problem_unavailable
        BiometricResult.LockedOut -> R.string.vault_problem_locked_out
        else -> R.string.vault_problem_error
    }
