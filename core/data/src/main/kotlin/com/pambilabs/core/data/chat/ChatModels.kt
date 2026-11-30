package com.pambilabs.core.data.chat

/** The conversation from before there were several: it is still listed, and the backend has no id for it. */
const val DEFAULT_CHAT: String = com.pambilabs.core.database.DEFAULT_CHAT_ID

/** [Helper] is a family helper's reply to the user's request for help: their words, shown as data. */
enum class Sender { User, Pambi, Helper }

enum class SendState { Pending, Sending, Sent, Failed }

/** [Unknown] covers values added by a newer backend, so old apps never crash on them. */
enum class TaskStatus { Working, NeedsYou, Done, Failed, Cancelled, Unknown }

data class TaskCard(
    val title: String,
    val status: TaskStatus,
    /** Plain-language current step, e.g. "Searching for buses…". */
    val currentStep: String?,
)

/** A chat as the list shows it. */
data class ChatSummary(
    val id: String,
    /** What the user first asked; empty before that. */
    val title: String,
    val lastText: String?,
    /** What the chat's latest task is doing, so work going on in the background shows. Null if it has none. */
    val status: TaskStatus?,
    val updatedAtMillis: Long,
)

data class ChatMessage(
    val id: String,
    val sender: Sender,
    val text: String,
    val sendState: SendState,
    val createdAtMillis: Long,
    val task: TaskCard? = null,
    val link: MessageLink? = null,
    /** The backend's id of the task this message is part of; null for one outside a task, or from an old backend. */
    val taskRef: String? = null,
    /** For a [Sender.Helper] message, the helper's name ("From Riya"). */
    val senderName: String? = null,
    /** Documents the user attached to their message; saved to their files first. */
    val attachments: List<ChatAttachment> = emptyList(),
)

/**
 * A document attached to a message: one of the user's saved files (Connections > Files), by the backend's id. Pambi
 * is told its name and id and can attach it to a form; nobody reads its contents.
 */
data class ChatAttachment(
    val id: String,
    val name: String,
    val mimeType: String,
    /** Null when the phone could not tell. */
    val sizeBytes: Long? = null,
)

/** The most documents one message can carry; the backend refuses more. */
const val MAX_ATTACHMENTS: Int = 3

/** What a link under one of Pambi's messages opens. */
enum class LinkKind {
    /** The merchant's own app, on the cart Pambi filled: the user reviews and pays there. */
    MerchantApp,

    /**
     * Opens the page where the user does a step only they may do (a CAPTCHA, a password) in the app's own browser; the
     * url is "pambi-takeover:<taskId>".
     */
    Takeover,

    /** Opens the final page in the app's own review browser; the url is "pambi-review:<taskId>". */
    Review,

    /** A value from a newer backend: shown as a plain link. */
    Other,
}

data class MessageLink(
    val url: String,
    val label: String,
    val kind: LinkKind,
    /** The merchant's Android app to open the link in; null to let Android choose. */
    val appPackage: String? = null,
)
