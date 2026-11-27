package com.pambilabs.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pambilabs.core.data.bills.Bill
import com.pambilabs.core.data.bills.BillSource
import com.pambilabs.core.data.bills.BillStatus
import com.pambilabs.core.designsystem.PambiGroupedCard
import com.pambilabs.core.designsystem.PambiIconAvatar
import com.pambilabs.core.designsystem.PambiListDivider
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
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") { Header(actions.onBack) }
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
                        if (i != bills.lastIndex) PambiListDivider()
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/** Back, the title, and one quiet line on what Pambi keeps and what "Mark paid" means. */
@Composable
private fun Header(onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 0.dp).size(48.dp)) {
            Icon(
                ConnectionsIcons.Back,
                contentDescription = stringResource(R.string.bills_back),
                modifier = Modifier.mirrorInRtl(),
            )
        }
        Text(
            stringResource(R.string.bills_title),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
        )
        Text(
            stringResource(R.string.bills_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/**
 * One bill: the biller and amount, a due-date chip (red when overdue, amber when due soon) and where it came from.
 * Mark paid and Dismiss sit in the overflow menu, and TalkBack offers them as actions on the row.
 */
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
    val urgency =
        when {
            overdue -> DueUrgency.Overdue
            soon -> DueUrgency.Soon
            bill.dueDate == null -> DueUrgency.Unknown
            else -> DueUrgency.Later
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
    val paidLabel = stringResource(R.string.bills_mark_paid_named, name)
    val dismissLabel = stringResource(R.string.bills_dismiss_named, name)
    var menu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.Top,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .semantics {
                    if (!busy) {
                        customActions =
                            listOf(
                                CustomAccessibilityAction(paidLabel) {
                                    actions.onMarkPaid(bill)
                                    true
                                },
                                CustomAccessibilityAction(dismissLabel) {
                                    actions.onDismiss(bill)
                                    true
                                },
                            )
                    }
                }.padding(start = 14.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
    ) {
        PambiIconAvatar(ConnectionsIcons.Receipt, size = 40.dp)
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                if (amount != null) {
                    Text(amount, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                } else {
                    Text(
                        stringResource(R.string.bills_amount_unknown),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            DueChip(due, urgency)
            if (details.isNotEmpty()) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box {
            IconButton(
                onClick = { menu = true },
                enabled = !busy,
                modifier = Modifier.size(48.dp).testTag("$BILL_MENU_TAG-${bill.id}"),
            ) {
                Icon(
                    ConnectionsIcons.More,
                    contentDescription = stringResource(R.string.bills_more_named, name),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.bills_mark_paid)) },
                    leadingIcon = { Icon(ConnectionsIcons.Check, contentDescription = null) },
                    onClick = {
                        menu = false
                        actions.onMarkPaid(bill)
                    },
                    modifier = Modifier.semantics { contentDescription = paidLabel },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.bills_dismiss)) },
                    leadingIcon = { Icon(ConnectionsIcons.Close, contentDescription = null) },
                    onClick = {
                        menu = false
                        actions.onDismiss(bill)
                    },
                    modifier = Modifier.semantics { contentDescription = dismissLabel },
                )
            }
        }
    }
}

internal const val BILL_MENU_TAG = "bill-menu"

private enum class DueUrgency { Overdue, Soon, Later, Unknown }

/** "Overdue by 2 days" in red, "Due in 3 days" in amber, the rest plain muted text. The words carry it, not just the colour. */
@Composable
private fun DueChip(
    text: String,
    urgency: DueUrgency,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < DARK_LUMINANCE
    val colors = MaterialTheme.colorScheme
    val (fg, bg) =
        when (urgency) {
            DueUrgency.Overdue -> {
                val red = if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E)
                red to red.copy(alpha = if (dark) 0.16f else 0.10f)
            }

            DueUrgency.Soon -> {
                val amber = if (dark) Color(0xFFFFC857) else Color(0xFF8A5A00)
                amber to amber.copy(alpha = if (dark) 0.16f else 0.12f)
            }

            DueUrgency.Later, DueUrgency.Unknown -> {
                colors.onSurfaceVariant to Color.Transparent
            }
        }
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier =
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(bg)
                .padding(horizontal = if (bg == Color.Transparent) 0.dp else 8.dp, vertical = 3.dp),
    )
}

private const val DARK_LUMINANCE = 0.3f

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
