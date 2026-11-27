package com.pambilabs.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.bills.Bill
import com.pambilabs.core.data.bills.BillSource
import com.pambilabs.core.data.bills.BillStatus
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.core.designsystem.PambiSectionHeader
import com.pambilabs.core.designsystem.formatRupees
import com.pambilabs.core.designsystem.mirrorInRtl
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** What the bills screen can ask for. */
internal data class BillsActions(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onMarkPaid: (Bill) -> Unit,
    val onDismiss: (Bill) -> Unit,
    val onUndo: () -> Unit,
    val onUndoShown: () -> Unit,
    val onMessageShown: () -> Unit,
) {
    companion object {
        fun from(
            vm: BillsViewModel,
            onBack: () -> Unit,
        ) = BillsActions(
            onBack = onBack,
            onRetry = vm::refresh,
            onMarkPaid = vm::onMarkPaid,
            onDismiss = vm::onDismiss,
            onUndo = vm::onUndo,
            onUndoShown = vm::onUndoShown,
            onMessageShown = vm::onMessageShown,
        )
    }
}

/** The open bills, soonest due first, each with Mark paid and Dismiss. [today] decides "Due in 3 days". */
@Composable
internal fun BillsScreen(
    state: BillsUiState,
    today: LocalDate,
    actions: BillsActions,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val message = state.message?.let { stringResource(it.messageRes()) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            actions.onMessageShown()
        }
    }
    val undo = state.undo
    val undoText =
        undo?.let {
            val name = it.bill.displayName()
            stringResource(
                if (it.status == BillStatus.Paid) R.string.bills_marked_paid else R.string.bills_dismissed,
                name,
            )
        }
    val undoLabel = stringResource(R.string.bills_undo)
    LaunchedEffect(undo) {
        if (undo != null && undoText != null) {
            val result = snackbar.showSnackbar(undoText, actionLabel = undoLabel, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) actions.onUndo() else actions.onUndoShown()
        }
    }
    val dates = rememberDateFormatter()

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(actions.onBack)
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "intro") { PambiInfoNote(stringResource(R.string.bills_intro)) }
                if (!sectionStatus("bills", state.bills, null, actions.onRetry)) return@LazyColumn
                val bills = state.bills.items
                if (bills.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(ConnectionsIcons.Receipt, R.string.bills_empty_title, R.string.bills_empty_body)
                    }
                    return@LazyColumn
                }
                item(key = "open-title") {
                    PambiSectionHeader(stringResource(R.string.bills_group_open), count = bills.size)
                }
                item(key = "open-rows") {
                    PambiGroupedCard {
                        bills.forEachIndexed { i, bill ->
                            BillRow(
                                bill = bill,
                                today = today,
                                dates = dates,
                                busy = bill.id in state.busyIds,
                                actions = actions,
                            )
                            if (i != bills.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun TopBar(onBack: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                ConnectionsIcons.Back,
                contentDescription = stringResource(R.string.bills_back),
                modifier = Modifier.mirrorInRtl(),
            )
        }
        Text(
            stringResource(R.string.bills_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 4.dp).semantics { heading() },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillRow(
    bill: Bill,
    today: LocalDate,
    dates: DateTimeFormatter,
    busy: Boolean,
    actions: BillsActions,
) {
    val name = bill.displayName()
    val due = dueText(bill.dueDate, today, dates)
    val overdue = bill.dueDate?.isBefore(today) == true
    val soon = !overdue && bill.dueDate?.let { ChronoUnit.DAYS.between(today, it) <= SOON_DAYS } == true
    val dueColor =
        when {
            overdue -> MaterialTheme.colorScheme.error
            soon -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val details =
        listOfNotNull(
            bill.accountHint?.let { stringResource(R.string.bills_account, it) },
            bill.period,
            when (bill.source) {
                BillSource.Gmail -> stringResource(R.string.bills_from_gmail)
                BillSource.Shared -> stringResource(R.string.bills_from_shared)
                BillSource.Other -> null
            },
        ).joinToString(" · ")
    val amount = bill.amountText()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            PambiIconAvatar(ConnectionsIcons.Receipt, size = 40.dp, accent = overdue || soon)
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            ) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                Text(due, style = MaterialTheme.typography.bodyMedium, color = dueColor)
                if (details.isNotEmpty()) {
                    Text(
                        details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                amount ?: stringResource(R.string.bills_amount_unknown),
                style =
                    if (amount !=
                        null
                    ) {
                        MaterialTheme.typography.titleMedium
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
                fontWeight = if (amount != null) FontWeight.SemiBold else null,
                color = if (amount != null) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val paidLabel = stringResource(R.string.bills_mark_paid_named, name)
        val dismissLabel = stringResource(R.string.bills_dismiss_named, name)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 52.dp),
        ) {
            OutlinedButton(
                onClick = { actions.onMarkPaid(bill) },
                enabled = !busy,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = paidLabel },
            ) {
                Icon(ConnectionsIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.bills_mark_paid), modifier = Modifier.padding(start = 6.dp))
            }
            TextButton(
                onClick = { actions.onDismiss(bill) },
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = dismissLabel },
            ) {
                Text(stringResource(R.string.bills_dismiss))
            }
        }
    }
}

@Composable
private fun Bill.displayName(): String = biller.ifBlank { stringResource(R.string.bills_unnamed) }

/** The backend's own "₹1,240" when it sent one, else the paise in Indian grouping; null when unknown. */
private fun Bill.amountText(): String? = amountDisplay ?: amountPaise?.let(::formatRupees)

@Composable
private fun dueText(
    due: LocalDate?,
    today: LocalDate,
    dates: DateTimeFormatter,
): String {
    if (due == null) return stringResource(R.string.bills_no_due_date)
    val days = ChronoUnit.DAYS.between(today, due)
    return when {
        days < 0 -> pluralStringResource(R.plurals.bills_overdue, (-days).toInt(), -days)
        days == 0L -> stringResource(R.string.bills_due_today)
        days == 1L -> stringResource(R.string.bills_due_tomorrow)
        days <= RELATIVE_DAYS -> pluralStringResource(R.plurals.bills_due_in, days.toInt(), days)
        else -> stringResource(R.string.bills_due_on, dates.format(due))
    }
}

/** Due within this many days is shown in the accent colour. */
private const val SOON_DAYS = 3L

/** Further out than this, the date is shown instead of "Due in N days". */
private const val RELATIVE_DAYS = 14L
