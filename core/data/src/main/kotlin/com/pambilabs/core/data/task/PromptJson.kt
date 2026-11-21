package com.pambilabs.core.data.task

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Flat storage form of [TaskPrompt]. Unknown kinds decode to null so an older app shows no prompt
 * instead of crashing on something a newer backend invented.
 */
@Serializable
internal data class PromptJson(
    val kind: String,
    val question: String? = null,
    val options: List<OptionJson> = emptyList(),
    val approval: ApprovalJson? = null,
    val payment: PaymentJson? = null,
) {
    @Serializable
    data class OptionJson(
        val id: String,
        val title: String,
        val subtitle: String? = null,
        val priceMinor: Long? = null,
        val etaMinutes: Int? = null,
    )

    @Serializable
    data class ItemJson(
        val name: String,
        val quantity: Int,
        val priceMinor: Long,
    )

    @Serializable
    data class ApprovalJson(
        val approvalId: String,
        val taskId: String,
        val merchant: String,
        val items: List<ItemJson>,
        val totalMinor: Long,
        val address: String? = null,
        val etaMinutes: Int? = null,
        val cancellationNote: String? = null,
        val quoteHash: String = "",
        val paymentNote: String? = null,
    )

    @Serializable
    data class PaymentJson(
        val upiUri: String,
        val amountMinor: Long,
        val payeeName: String,
    )
}

private val json = Json { ignoreUnknownKeys = true }

internal fun TaskPrompt.encode(): String =
    json.encodeToString(
        PromptJson.serializer(),
        when (this) {
            is TaskPrompt.Choice -> {
                PromptJson(
                    kind = "choice",
                    question = question,
                    options =
                        options.map {
                            PromptJson.OptionJson(it.id, it.title, it.subtitle, it.priceMinor, it.etaMinutes)
                        },
                )
            }

            is TaskPrompt.Approval -> {
                PromptJson(
                    kind = "approval",
                    approval =
                        PromptJson.ApprovalJson(
                            approvalId = request.approvalId,
                            taskId = request.taskId,
                            merchant = request.merchant,
                            items = request.items.map { PromptJson.ItemJson(it.name, it.quantity, it.priceMinor) },
                            totalMinor = request.totalMinor,
                            address = request.address,
                            etaMinutes = request.etaMinutes,
                            cancellationNote = request.cancellationNote,
                            quoteHash = request.quoteHash,
                            paymentNote = request.paymentNote,
                        ),
                )
            }

            is TaskPrompt.Payment -> {
                PromptJson(
                    kind = "payment",
                    payment = PromptJson.PaymentJson(request.upiUri, request.amountMinor, request.payeeName),
                )
            }
        },
    )

internal fun decodePrompt(raw: String?): TaskPrompt? {
    if (raw == null) return null
    val dto = runCatching { json.decodeFromString(PromptJson.serializer(), raw) }.getOrNull() ?: return null
    return when (dto.kind) {
        "choice" -> {
            TaskPrompt.Choice(
                question = dto.question.orEmpty(),
                options =
                    dto.options.map {
                        ChoiceOption(it.id, it.title, it.subtitle, it.priceMinor, it.etaMinutes)
                    },
            )
        }

        "approval" -> {
            dto.approval?.let { a ->
                TaskPrompt.Approval(
                    ApprovalRequest(
                        approvalId = a.approvalId,
                        taskId = a.taskId,
                        merchant = a.merchant,
                        items = a.items.map { ApprovalItem(it.name, it.quantity, it.priceMinor) },
                        totalMinor = a.totalMinor,
                        address = a.address,
                        etaMinutes = a.etaMinutes,
                        cancellationNote = a.cancellationNote,
                        quoteHash = a.quoteHash,
                        paymentNote = a.paymentNote,
                    ),
                )
            }
        }

        "payment" -> {
            dto.payment?.let {
                TaskPrompt.Payment(PaymentRequest(it.upiUri, it.amountMinor, it.payeeName))
            }
        }

        else -> {
            null
        }
    }
}
