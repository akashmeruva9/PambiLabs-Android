package com.pambilabs.core.data.chat

enum class Sender { User, Pambi }

enum class SendState { Pending, Sending, Sent, Failed }

/** [Unknown] covers values added by a newer backend, so old apps never crash on them. */
enum class TaskStatus { Working, NeedsYou, Done, Failed, Cancelled, Unknown }

data class TaskCard(
    val title: String,
    val status: TaskStatus,
    /** Plain-language current step, e.g. "Searching for buses…". */
    val currentStep: String?,
)

data class ChatMessage(
    val id: String,
    val sender: Sender,
    val text: String,
    val sendState: SendState,
    val createdAtMillis: Long,
    val task: TaskCard? = null,
)
