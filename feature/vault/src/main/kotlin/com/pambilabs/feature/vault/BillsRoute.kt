package com.pambilabs.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.designsystem.SecureWindowEffect
import java.time.LocalDate

@Composable
fun BillsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BillsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Amounts and billers are private: no screenshots or recents preview, like the Connections tab.
    SecureWindowEffect()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val actions = remember(viewModel, onBack) { BillsActions.from(viewModel, onBack) }
    BillsScreen(state = state, today = LocalDate.now(), actions = actions, modifier = modifier)
}
