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
 * The user's device signs [signingPayload], so what is shown is exactly what is approved.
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
) {
    /** A fixed, unambiguous byte string. The backend rebuilds it from its own record to verify the signature. */
    fun signingPayload(): ByteArray =
        buildString {
            append("pambi-approval-v1\n")
            append("approval=").append(approvalId).append('\n')
            append("task=").append(taskId).append('\n')
            append("merchant=").append(merchant).append('\n')
            items.forEach {
                append(
                    "item=",
                ).append(it.name).append('|').append(it.quantity).append('|').append(it.priceMinor).append('\n')
            }
            append("total=").append(totalMinor).append('\n')
            append("currency=INR\n")
            append("address=").append(address.orEmpty()).append('\n')
        }.toByteArray(Charsets.UTF_8)
}

data class PaymentRequest(
    /** A upi://pay link built by the backend from the merchant's real payment request. */
    val upiUri: String,
    val amountMinor: Long,
    val payeeName: String,
)
