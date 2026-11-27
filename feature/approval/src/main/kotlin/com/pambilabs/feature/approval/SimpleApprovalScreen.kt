package com.pambilabs.feature.approval

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.SecureWindowEffect
import com.pambilabs.core.designsystem.SimpleButton
import com.pambilabs.core.designsystem.SimpleButtonTone
import com.pambilabs.core.designsystem.SimpleCard
import com.pambilabs.core.designsystem.SimpleTopBar
import com.pambilabs.core.designsystem.formatRupees
import kotlinx.coroutines.launch

/**
 * The big approval screen for simple mode. Same card data and the same signing as [ApprovalRoute]: the quote's own
 * fields only, Pay needs biometrics and the device signature, nothing confirms by itself, and there is no countdown.
 * The card is read aloud; voice can never pay.
 */
@Composable
fun SimpleApprovalRoute(
    onApproved: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ApprovalViewModel = hiltViewModel(),
    help: ApprovalHelpViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val extra by help.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val promptTitle = stringResource(R.string.approval_prompt_title)
    val promptSubtitle =
        state.request?.let {
            stringResource(
                R.string.approval_prompt_subtitle,
                formatRupees(it.totalMinor),
                it.merchant,
            )
        }
    val spoken = state.request?.let { spokenCard(it) }

    SecureWindowEffect()
    LaunchedEffect(state.phase) { if (state.phase == ApprovalPhase.Approved) onApproved() }
    LaunchedEffect(extra.declined) { if (extra.declined) onBack() }
    LaunchedEffect(state.request?.approvalId) { spoken?.let { help.speak(it, locale) } }

    PambiSimpleTheme {
        SimpleApprovalScreen(
            state = state,
            help = extra,
            onPay = {
                help.stopSpeaking()
                activity?.let { scope.launch { viewModel.approve(it, promptTitle, promptSubtitle) } }
            },
            onDecline = help::onDecline,
            onAsk = help::onAskFamily,
            onReadAgain = { spoken?.let { help.speak(it, locale) } },
            onBack = onBack,
            modifier = modifier,
        )
    }
}

/** What is read aloud: built here from the app's words and the quote's own values, never from page or model text. */
@Composable
private fun spokenCard(request: ApprovalRequest): String {
    val total = formatRupees(request.totalMinor)
    val what =
        request.items
            .firstOrNull()
            ?.name
            ?.ifBlank { null }
    return listOfNotNull(
        if (what != null) {
            stringResource(R.string.simple_approval_speak_item, what, total, request.merchant)
        } else {
            stringResource(R.string.simple_approval_speak, total, request.merchant)
        },
        request.address?.let { stringResource(R.string.simple_approval_speak_details, it) },
        stringResource(R.string.simple_approval_speak_how),
    ).joinToString(" ")
}

@Composable
internal fun SimpleApprovalScreen(
    state: ApprovalUiState,
    help: ApprovalHelpUiState,
    onPay: () -> Unit,
    onDecline: () -> Unit,
    onAsk: () -> Unit,
    onReadAgain: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        SimpleTopBar(
            title = stringResource(R.string.simple_approval_title),
            backLabel = stringResource(R.string.simple_approval_back),
            onBack = onBack,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            val request = state.request
            if (request == null) {
                Text(
                    stringResource(if (state.isLoaded) R.string.approval_gone else R.string.approval_loading),
                    style = MaterialTheme.typography.bodyLarge,
                )
                return@Column
            }
            val total = formatRupees(request.totalMinor)
            SimpleCard {
                Text(request.merchant, style = MaterialTheme.typography.titleLarge)
                request.items.forEach { item ->
                    Text(
                        if (item.quantity > 1) {
                            stringResource(R.string.approval_item, item.name, item.quantity)
                        } else {
                            item.name
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.approval_total),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(total, style = MaterialTheme.typography.displaySmall)
                }
                request.address?.let { Detail(stringResource(R.string.approval_address), it) }
                request.paymentNote?.let { Detail(stringResource(R.string.approval_payment), it) }
                request.cancellationNote?.let { Detail(stringResource(R.string.approval_cancellation), it) }
                SimpleButton(
                    stringResource(R.string.simple_approval_read_again),
                    onClick = onReadAgain,
                    tone = SimpleButtonTone.Neutral,
                    icon = PambiIcons.Replay,
                )
            }
            state.problem?.let { problem ->
                SimpleCard(accent = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
                    Text(stringResource(problem.messageText()), style = MaterialTheme.typography.bodyLarge)
                }
            }
            help.notice?.let { notice ->
                SimpleCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(noticeText(notice, help.helper), style = MaterialTheme.typography.bodyLarge)
                }
            }
            val working = state.phase == ApprovalPhase.Signing || state.phase == ApprovalPhase.Sending
            SimpleButton(
                text =
                    if (state.phase == ApprovalPhase.Sending) {
                        stringResource(R.string.approval_sending)
                    } else {
                        stringResource(R.string.simple_approval_pay, total)
                    },
                onClick = onPay,
                enabled = state.canApprove && !help.busy,
                tone = SimpleButtonTone.Go,
                icon = PambiIcons.Check,
            )
            Text(
                stringResource(R.string.simple_approval_pay_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SimpleButton(
                stringResource(R.string.simple_approval_dont_pay),
                onClick = onDecline,
                enabled = !working && !help.busy,
                tone = SimpleButtonTone.Neutral,
                icon = PambiIcons.Close,
            )
            SimpleButton(
                if (help.helper.isBlank()) {
                    stringResource(R.string.simple_approval_ask_family)
                } else {
                    stringResource(R.string.simple_approval_ask, help.helper)
                },
                onClick = onAsk,
                enabled = !working && !help.busy,
                tone = SimpleButtonTone.Neutral,
                icon = PambiIcons.Family,
            )
        }
    }
}

@Composable
private fun noticeText(
    notice: ApprovalHelpNotice,
    helper: String,
): String =
    when (notice) {
        is ApprovalHelpNotice.Asked -> {
            if (notice.reached == 1 && helper.isNotBlank()) {
                stringResource(R.string.simple_approval_asked_one, helper)
            } else {
                pluralStringResource(R.plurals.simple_approval_asked, notice.reached, notice.reached)
            }
        }

        ApprovalHelpNotice.NoHelpers -> {
            stringResource(R.string.simple_approval_no_helpers)
        }

        ApprovalHelpNotice.Offline -> {
            stringResource(R.string.approval_problem_could_not_send)
        }

        ApprovalHelpNotice.Failed -> {
            stringResource(R.string.simple_approval_failed)
        }
    }

private fun ApprovalProblem.messageText(): Int =
    when (this) {
        ApprovalProblem.CouldNotSend -> R.string.approval_problem_could_not_send
        ApprovalProblem.NoLongerValid -> R.string.approval_problem_no_longer_valid
        ApprovalProblem.NoScreenLock -> R.string.approval_problem_no_screen_lock
        ApprovalProblem.LockedOut -> R.string.approval_problem_locked_out
        ApprovalProblem.KeyRenewed -> R.string.approval_problem_key_renewed
        ApprovalProblem.CouldNotConfirmIdentity -> R.string.approval_problem_identity
    }

@Composable
private fun Detail(
    label: String,
    value: String,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
