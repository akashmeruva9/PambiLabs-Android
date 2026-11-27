package com.pambilabs.feature.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.bills.Bill
import com.pambilabs.core.data.bills.BillStatus
import com.pambilabs.core.data.bills.BillsRepository
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** A bill the user just marked paid or dismissed, offered back with Undo until the message goes away. */
data class BillUndo(
    val bill: Bill,
    val status: BillStatus,
)

data class BillsUiState(
    val bills: Section<Bill> = Section(),
    /** Bills with a change in flight. */
    val busyIds: Set<String> = emptySet(),
    /** The last change, shown with Undo; cleared with [BillsViewModel.onUndoShown]. */
    val undo: BillUndo? = null,
    /** A failed change, shown once and then cleared with [BillsViewModel.onMessageShown]. */
    val message: ConnectionsError? = null,
)

/**
 * The open bills Pambi found in the user's mail or shared files. Marking one paid or dismissed only records what
 * the user says; Pambi never pays a bill from here.
 */
@HiltViewModel
class BillsViewModel
    @Inject
    constructor(
        private val repository: BillsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(BillsUiState())
        val uiState: StateFlow<BillsUiState> = _uiState.asStateFlow()

        private var load: Job? = null

        /** A change's key per bill and status, kept after no answer so a retry is not a second change. */
        private val keys = mutableMapOf<Pair<String, BillStatus>, String>()

        /** Reads the open bills. Called when the screen is shown and by Try again. */
        fun refresh() {
            load?.cancel()
            _uiState.update { it.copy(bills = it.bills.copy(isLoading = true, error = null)) }
            load =
                viewModelScope.launch {
                    when (val r = repository.bills()) {
                        is ConnectionsResult.Success -> {
                            _uiState.update {
                                it.copy(bills = Section(items = r.value.filter { b -> b.isOpen() }, loaded = true))
                            }
                        }

                        is ConnectionsResult.Failure -> {
                            _uiState.update { it.copy(bills = it.bills.copy(isLoading = false, error = r.error)) }
                        }
                    }
                }
        }

        fun onMarkPaid(bill: Bill) = change(bill, BillStatus.Paid)

        fun onDismiss(bill: Bill) = change(bill, BillStatus.Dismissed)

        /** Puts the last bill back on the list. */
        fun onUndo() {
            val undo = _uiState.value.undo ?: return
            _uiState.update { it.copy(undo = null) }
            change(undo.bill.copy(status = undo.status), BillStatus.Open)
        }

        fun onUndoShown() = _uiState.update { it.copy(undo = null) }

        fun onMessageShown() = _uiState.update { it.copy(message = null) }

        /**
         * The bill leaves (or, for Undo, comes back to) the list at once and goes back if the backend refuses.
         * "Not there any more" is not an error: the list is read again.
         */
        private fun change(
            bill: Bill,
            status: BillStatus,
        ) {
            if (bill.id in _uiState.value.busyIds) return
            val key = keys.getOrPut(bill.id to status) { UUID.randomUUID().toString() }
            val before = _uiState.value.bills.items
            _uiState.update {
                it.copy(
                    busyIds = it.busyIds + bill.id,
                    bills = it.bills.copy(items = it.bills.items.applying(bill, status)),
                )
            }
            viewModelScope.launch {
                val r = repository.setStatus(key, bill.id, status)
                if (r !is ConnectionsResult.Failure ||
                    r.error != ConnectionsError.Network
                ) {
                    keys.remove(bill.id to status)
                }
                when (r) {
                    is ConnectionsResult.Success -> {
                        _uiState.update {
                            it.copy(
                                busyIds = it.busyIds - bill.id,
                                bills = it.bills.copy(items = it.bills.items.applying(r.value, r.value.status)),
                                undo = if (status == BillStatus.Open) null else BillUndo(bill, status),
                            )
                        }
                    }

                    is ConnectionsResult.Failure -> {
                        if (r.error == ConnectionsError.NotFound) {
                            _uiState.update { it.copy(busyIds = it.busyIds - bill.id) }
                            refresh()
                        } else {
                            _uiState.update {
                                it.copy(
                                    busyIds = it.busyIds - bill.id,
                                    bills = it.bills.copy(items = before),
                                    message = r.error,
                                )
                            }
                        }
                    }
                }
            }
        }

        /** Removes a bill that is no longer open, or puts an open one back in due-date order. */
        private fun List<Bill>.applying(
            bill: Bill,
            status: BillStatus,
        ): List<Bill> {
            val rest = filterNot { it.id == bill.id }
            if (status != BillStatus.Open) return rest
            return (rest + bill.copy(status = BillStatus.Open)).sortedWith(SOONEST_FIRST)
        }

        private fun Bill.isOpen(): Boolean = status == BillStatus.Open || status == BillStatus.Unknown

        private companion object {
            /** The backend's order: soonest due first, bills with no due date last. */
            val SOONEST_FIRST: Comparator<Bill> =
                compareBy<Bill, java.time.LocalDate?>(nullsLast()) { it.dueDate }.thenBy { it.biller }
        }
    }
