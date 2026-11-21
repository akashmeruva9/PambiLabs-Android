package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.ApprovalDto
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.task.ApprovalItem
import com.pambilabs.core.data.task.ApprovalRequest
import com.pambilabs.core.data.task.TaskPrompt
import java.math.BigDecimal
import java.math.RoundingMode

internal fun TaskDto.status(): TaskStatus =
    when (state) {
        "running" -> TaskStatus.Working
        "waiting_user", "waiting_approval" -> TaskStatus.NeedsYou
        "succeeded" -> TaskStatus.Done
        "failed" -> TaskStatus.Failed
        "cancelled" -> TaskStatus.Cancelled
        else -> TaskStatus.Unknown
    }

internal fun TaskDto.isEnded(): Boolean = status() in setOf(TaskStatus.Done, TaskStatus.Failed, TaskStatus.Cancelled)

/**
 * What the user must do for this task, in the app's terms. Only an approval has its own screen: a question or a
 * code request is already in the chat as Pambi's message, and the user answers by typing.
 *
 * Fails closed: an approval whose total cannot be read exactly is not offered, so the user is never asked to
 * sign an amount the app could not show them correctly.
 */
internal fun TaskDto.prompt(ownerId: String): TaskPrompt? {
    val a = approval ?: return null
    if (state != "waiting_approval" || a.state != "pending" || a.hash.isEmpty()) return null
    return a.toRequest(ownerId)?.let { TaskPrompt.Approval(it) }
}

private fun ApprovalDto.toRequest(ownerId: String): ApprovalRequest? {
    val total = rupeesToPaise(quote.total) ?: return null
    return ApprovalRequest(
        approvalId = id,
        quoteHash = hash,
        taskId = ownerId,
        merchant = quote.seller.ifBlank { host },
        items = listOf(ApprovalItem(quote.title, 1, total)),
        totalMinor = total,
        address = quote.details.ifBlank { null },
        etaMinutes = null,
        cancellationNote = quote.cancellation.ifBlank { null },
        paymentNote = quote.payment.ifBlank { null },
    )
}

private val MONEY = Regex("""^(?:₹|Rs\.?|INR)?\s*(\d{1,3}(?:,\d{2,3})*|\d+)(\.\d{1,2})?$""", RegexOption.IGNORE_CASE)

/** "₹1,299.50" is 129950. Null for anything that is not plainly an amount in rupees. */
internal fun rupeesToPaise(text: String): Long? {
    val match = MONEY.matchEntire(text.trim()) ?: return null
    val whole = match.groupValues[1].replace(",", "")
    val fraction = match.groupValues[2]
    return runCatching {
        BigDecimal(whole + fraction)
            .setScale(2, RoundingMode.UNNECESSARY)
            .movePointRight(2)
            .longValueExact()
    }.getOrNull()
}
