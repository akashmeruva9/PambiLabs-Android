package com.pambilabs.feature.approval

import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.task.ApprovalRequest
import com.pambilabs.core.designsystem.SecureWindowEffect
import com.pambilabs.core.designsystem.formatRupees
import kotlinx.coroutines.launch

@Composable
fun ApprovalRoute(
    onApproved: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ApprovalViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val promptTitle = stringResource(R.string.approval_prompt_title)
    val promptSubtitle =
        state.request?.let {
            stringResource(R.string.approval_prompt_subtitle, formatRupees(it.totalMinor), it.merchant)
        }

    // This screen shows what is about to be paid: no screenshots, hidden in recents.
    SecureWindowEffect()
    LaunchedEffect(state.phase) {
        if (state.phase == ApprovalPhase.Approved) onApproved()
    }

    ApprovalScreen(
        state = state,
        onApprove = {
            activity?.let { scope.launch { viewModel.approve(it, promptTitle, promptSubtitle) } }
        },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
internal fun ApprovalScreen(
    state: ApprovalUiState,
    onApprove: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TextButton(
            onClick = onBack,
            enabled = state.phase == ApprovalPhase.Review,
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp),
        ) {
            Text(stringResource(R.string.approval_not_now))
        }
        val request = state.request
        if (request == null) {
            Text(
                text = stringResource(if (state.isLoaded) R.string.approval_gone else R.string.approval_loading),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
            return@Column
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Text(text = stringResource(R.string.approval_title), style = MaterialTheme.typography.headlineMedium)
            Summary(request)
            state.problem?.let {
                Text(
                    text = stringResource(it.messageRes()),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
        }
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StoppedHere()
            Text(text = stringResource(R.string.approval_confirm_hint), style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = onApprove,
                enabled = state.canApprove,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                if (state.phase == ApprovalPhase.Signing || state.phase == ApprovalPhase.Sending) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp), strokeWidth = 2.dp)
                }
                Text(
                    stringResource(
                        when (state.phase) {
                            ApprovalPhase.Sending -> R.string.approval_sending
                            else -> R.string.approval_approve
                        },
                        formatRupees(request.totalMinor),
                    ),
                )
            }
        }
    }
}

@StringRes
private fun ApprovalProblem.messageRes(): Int =
    when (this) {
        ApprovalProblem.CouldNotSend -> R.string.approval_problem_could_not_send
        ApprovalProblem.NoLongerValid -> R.string.approval_problem_no_longer_valid
        ApprovalProblem.NoScreenLock -> R.string.approval_problem_no_screen_lock
        ApprovalProblem.LockedOut -> R.string.approval_problem_locked_out
        ApprovalProblem.KeyRenewed -> R.string.approval_problem_key_renewed
        ApprovalProblem.CouldNotConfirmIdentity -> R.string.approval_problem_identity
    }

/** Built only from the structured request, never from free text. */
@Composable
private fun Summary(request: ApprovalRequest) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = request.merchant, style = MaterialTheme.typography.titleLarge)
            request.items.forEach { item ->
                Row {
                    // "× 1" is noise: the backend sends one line for the whole quote, so say the quantity
                    // only when it is more than one.
                    Text(
                        text =
                            if (item.quantity == 1) {
                                item.name
                            } else {
                                stringResource(R.string.approval_item, item.name, item.quantity)
                            },
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatRupees(item.priceMinor * item.quantity),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            HorizontalDivider()
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.approval_total),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(text = formatRupees(request.totalMinor), style = MaterialTheme.typography.headlineLarge)
            }
            request.address?.let { Detail(R.string.approval_address, it) }
            request.etaMinutes?.let {
                Detail(R.string.approval_eta, pluralStringResource(R.plurals.approval_eta_minutes, it, it))
            }
            request.paymentNote?.let { Detail(R.string.approval_payment, it) }
            request.cancellationNote?.let { Detail(R.string.approval_cancellation, it) }
        }
    }
}

/**
 * The rule banner, right above the decision: the plain statement that Pambi has done the legwork and
 * stopped, and that nothing has happened yet. A soft tinted surface, not a saturated block, so the
 * Approve button stays the one hero on the screen (project rules section 1A).
 */
@Composable
private fun StoppedHere() {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.approval_stopped_here),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun Detail(
    @StringRes label: Int,
    value: String,
) {
    Column {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}
