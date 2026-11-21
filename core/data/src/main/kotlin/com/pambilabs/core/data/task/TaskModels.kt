package com.pambilabs.core.data.task

import com.pambilabs.core.data.chat.TaskStatus

data class TaskStep(
    val text: String,
    val atMillis: Long,
)

data class TaskDetail(
    val id: String,
    val title: String,
    val status: TaskStatus,
    /** Oldest first. The last one is what Pambi is doing now. */
    val steps: List<TaskStep>,
    /** What the task is waiting for, if anything. */
    val prompt: TaskPrompt?,
)

/** Money is always in paise (1/100 rupee) so no rounding ever creeps in. */
sealed interface TaskPrompt {
    data class Choice(
        val question: String,
        val options: List<ChoiceOption>,
    ) : TaskPrompt

    data class Approval(
        val request: ApprovalRequest,
    ) : TaskPrompt

    data class Payment(
        val request: PaymentRequest,
    ) : TaskPrompt
}

data class ChoiceOption(
    val id: String,
    val title: String,
    val subtitle: String?,
    val priceMinor: Long?,
    val etaMinutes: Int?,
)

data class ApprovalItem(
    val name: String,
    val quantity: Int,
    val priceMinor: Long,
)

/**
 * Everything the user is agreeing to, built from the merchant's own data (never from page text).
 *
 * What the device signs is [signingPayload]: the approval's id, the decision, and [quoteHash], the backend's
 * hash of the exact quote it showed. The backend checks the signature against its own stored hash, so a
 * signature cannot be moved to another quote, and the user can only be shown what the backend hashed.
 */
data class ApprovalRequest(
    val approvalId: String,
    val taskId: String,
    val merchant: String,
    val items: List<ApprovalItem>,
    val totalMinor: Long,
    val address: String?,
    val etaMinutes: Int?,
    val cancellationNote: String?,
    /** The backend's hash of this quote. Empty only for the offline stand-in, which has no backend to verify it. */
    val quoteHash: String = "",
    /** How it will be paid, as the merchant states it (e.g. "Cash on delivery"). */
    val paymentNote: String? = null,
) {
    /** Must match the backend's `approval_message`: UTF-8, line feeds between the parts, none at the end. */
    fun signingPayload(): ByteArray = "pambi-approval-v1\n$approvalId\napprove\n$quoteHash".toByteArray(Charsets.UTF_8)
}

data class PaymentRequest(
    /** A upi://pay link built by the backend from the merchant's real payment request. */
    val upiUri: String,
    val amountMinor: Long,
    val payeeName: String,
)
