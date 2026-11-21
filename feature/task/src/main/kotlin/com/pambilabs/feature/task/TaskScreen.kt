package com.pambilabs.feature.task

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.task.ChoiceOption
import com.pambilabs.core.data.task.PaymentRequest
import com.pambilabs.core.data.task.TaskDetail
import com.pambilabs.core.data.task.TaskPrompt
import com.pambilabs.core.designsystem.formatRupees

@Composable
fun TaskRoute(
    onBack: () -> Unit,
    onReviewApproval: (taskId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TaskViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val chooserTitle = stringResource(R.string.task_pay_chooser_title)

    TaskScreen(
        state = state,
        onBack = onBack,
        onChoose = viewModel::onChoose,
        onCancel = viewModel::onCancel,
        onReviewApproval = onReviewApproval,
        onPay = { payment ->
            if (viewModel.isPaymentLinkSafe(payment.upiUri)) {
                val intent = Intent(Intent.ACTION_VIEW, payment.upiUri.toUri())
                try {
                    context.startActivity(Intent.createChooser(intent, chooserTitle))
                } catch (_: ActivityNotFoundException) {
                    viewModel.onNoUpiApp()
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun TaskScreen(
    state: TaskUiState,
    onBack: () -> Unit,
    onChoose: (String) -> Unit,
    onCancel: () -> Unit,
    onReviewApproval: (String) -> Unit,
    onPay: (PaymentRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.task_back))
        }
        val task = state.task
        if (task == null) {
            Text(
                text = stringResource(if (state.isLoaded) R.string.task_not_found else R.string.task_loading),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
            return@Column
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Header(task)
            Timeline(task)
            task.prompt?.let { Prompt(it, task.id, state.isActing, onChoose, onReviewApproval, onPay) }
            state.problem?.let {
                Text(
                    text = stringResource(it.messageRes()),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (task.status == TaskStatus.Working || task.status == TaskStatus.NeedsYou) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !state.isActing,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(16.dp),
            ) {
                Text(stringResource(R.string.task_cancel))
            }
        }
    }
}

@StringRes
private fun TaskProblem.messageRes(): Int =
    when (this) {
        TaskProblem.CouldNotSend -> R.string.task_problem_could_not_send
        TaskProblem.NoUpiApp -> R.string.task_problem_no_upi_app
        TaskProblem.BadPaymentLink -> R.string.task_problem_bad_link
    }

@Composable
private fun Header(task: TaskDetail) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = task.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        Text(
            text = stringResource(task.status.labelRes()),
            style = MaterialTheme.typography.labelLarge,
            color = task.status.color(),
        )
    }
}

@StringRes
private fun TaskStatus.labelRes(): Int =
    when (this) {
        TaskStatus.Working, TaskStatus.Unknown -> R.string.task_status_working
        TaskStatus.NeedsYou -> R.string.task_status_needs_you
        TaskStatus.Done -> R.string.task_status_done
        TaskStatus.Failed -> R.string.task_status_failed
        TaskStatus.Cancelled -> R.string.task_status_cancelled
    }

// The orange accent is reserved for "needs you"; a finished task is quiet.
@Composable
private fun TaskStatus.color() =
    when (this) {
        TaskStatus.Done -> MaterialTheme.colorScheme.onSurface
        TaskStatus.Failed -> MaterialTheme.colorScheme.error
        TaskStatus.NeedsYou -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

@Composable
private fun Timeline(task: TaskDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        task.steps.forEachIndexed { index, step ->
            val isCurrent = index == task.steps.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent && task.status == TaskStatus.Working) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(text = if (isCurrent) "●" else "✓", color = MaterialTheme.colorScheme.primary)
                }
                // The newest step is announced by TalkBack as it appears.
                Text(
                    text = step.text,
                    style = if (isCurrent) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    modifier =
                        Modifier
                            .padding(start = 12.dp)
                            .then(
                                if (isCurrent) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                            ),
                )
            }
        }
    }
}

@Composable
private fun Prompt(
    prompt: TaskPrompt,
    taskId: String,
    isActing: Boolean,
    onChoose: (String) -> Unit,
    onReviewApproval: (String) -> Unit,
    onPay: (PaymentRequest) -> Unit,
) {
    when (prompt) {
        is TaskPrompt.Choice -> {
            ChoicePicker(prompt, isActing, onChoose)
        }

        is TaskPrompt.Approval -> {
            PromptCard(R.string.task_approval_title, stringResource(R.string.task_approval_body)) {
                Text(
                    text = formatRupees(prompt.request.totalMinor),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Button(
                    onClick = { onReviewApproval(taskId) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.task_approval_review))
                }
            }
        }

        is TaskPrompt.Payment -> {
            PromptCard(R.string.task_payment_title, stringResource(R.string.task_payment_body)) {
                Button(
                    onClick = { onPay(prompt.request) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Text(stringResource(R.string.task_payment_pay, formatRupees(prompt.request.amountMinor)))
                }
            }
        }
    }
}

@Composable
private fun PromptCard(
    @StringRes title: Int,
    body: String,
    content: @Composable () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(text = body, style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

@Composable
private fun ChoicePicker(
    choice: TaskPrompt.Choice,
    isActing: Boolean,
    onChoose: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = choice.question, style = MaterialTheme.typography.titleMedium)
        choice.options.forEach { option ->
            OptionCard(option, enabled = !isActing, onClick = { onChoose(option.id) })
        }
    }
}

@Composable
private fun OptionCard(
    option: ChoiceOption,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = option.title, style = MaterialTheme.typography.titleMedium)
                option.subtitle?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
                option.etaMinutes?.let {
                    Text(
                        text = pluralStringResource(R.plurals.task_eta_minutes, it, it),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            option.priceMinor?.let {
                Text(text = formatRupees(it), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
