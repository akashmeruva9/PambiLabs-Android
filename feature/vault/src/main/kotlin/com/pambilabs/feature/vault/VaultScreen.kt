package com.pambilabs.feature.vault

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import com.pambilabs.core.designsystem.SecureWindowEffect
import com.pambilabs.core.security.BiometricResult
import kotlinx.coroutines.launch

@Composable
fun VaultRoute(
    modifier: Modifier = Modifier,
    viewModel: VaultViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val promptTitle = stringResource(R.string.vault_prompt_title)
    val promptSubtitle = stringResource(R.string.vault_prompt_subtitle)

    // Screenshots and the recents preview are blocked, and the Vault locks again when the user leaves.
    SecureWindowEffect()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.lock() }
    DisposableEffect(Unit) { onDispose { viewModel.lock() } }

    if (state.isUnlocked) {
        UnlockedVault(modifier)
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

@Composable
internal fun UnlockedVault(modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text(text = stringResource(R.string.vault_title), style = MaterialTheme.typography.headlineMedium)
        Text(text = stringResource(R.string.vault_unlocked_body), style = MaterialTheme.typography.bodyLarge)
        VaultSection(R.string.vault_section_connections, R.string.vault_section_connections_body)
        VaultSection(R.string.vault_section_logins, R.string.vault_section_logins_body)
        VaultSection(R.string.vault_section_upi, R.string.vault_section_upi_body)
        VaultSection(R.string.vault_section_documents, R.string.vault_section_documents_body)
    }
}

@Composable
private fun VaultSection(
    title: Int,
    body: Int,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(text = stringResource(body), style = MaterialTheme.typography.bodyMedium)
            Text(
                text = stringResource(R.string.vault_coming_soon),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
