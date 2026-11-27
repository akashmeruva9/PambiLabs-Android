package com.pambilabs.core.data.bills

import com.pambilabs.core.data.connections.ConnectionsResult

/** The bills Pambi found. Works with mail not connected too (the list is then what the user shared, or empty). */
interface BillsRepository {
    /** Open bills, or every bill with [includeClosed]; soonest due first. */
    suspend fun bills(includeClosed: Boolean = false): ConnectionsResult<List<Bill>>

    /**
     * Marks a bill paid, dismissed, or open again (undo). Only records what the user says; it never pays.
     * [idempotencyKey] stays the same when the same attempt is retried after no answer.
     */
    suspend fun setStatus(
        idempotencyKey: String,
        id: String,
        status: BillStatus,
    ): ConnectionsResult<Bill>
}
