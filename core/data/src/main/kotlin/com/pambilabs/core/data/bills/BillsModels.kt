package com.pambilabs.core.data.bills

import java.time.Instant
import java.time.LocalDate

/** Where the bill was found. A value the app does not know yet is [Other]. */
enum class BillSource { Gmail, Shared, Other }

/** What the user did with the bill. A value the app does not know yet is [Unknown]. */
enum class BillStatus { Open, Paid, Dismissed, Unknown }

/** A bill Pambi found in the user's mail or in a file they shared. Only the facts; never the mail itself. */
data class Bill(
    val id: String,
    val biller: String,
    /** A masked account or consumer number, like "••1234"; null when the bill had none. */
    val accountHint: String?,
    /** In paise; null when the amount could not be read. */
    val amountPaise: Long?,
    /** The backend's own formatting ("₹1,240"); preferred over formatting [amountPaise] on the phone. */
    val amountDisplay: String?,
    val dueDate: LocalDate?,
    /** The billing period as the bill names it ("Nov 2026"). */
    val period: String?,
    val source: BillSource,
    val status: BillStatus,
    val foundAt: Instant?,
)
