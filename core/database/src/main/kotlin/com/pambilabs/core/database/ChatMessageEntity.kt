package com.pambilabs.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Stored as strings so adding a value later never breaks old rows. Unknown values are tolerated on read. */
object SenderValue {
    const val USER = "user"
    const val PAMBI = "pambi"

    /** A family helper's reply to a help request: shown as their words, never given to the model. */
    const val HELPER = "helper"
}

object SendStateValue {
    /** In the outbox, waiting for a connection. */
    const val PENDING = "pending"
    const val SENDING = "sending"
    const val SENT = "sent"
    const val FAILED = "failed"
}

object TaskStatusValue {
    const val WORKING = "working"
    const val NEEDS_YOU = "needs_you"
    const val DONE = "done"
    const val FAILED = "failed"
    const val CANCELLED = "cancelled"
}

/** The id of the conversation that existed before there were several, and still has its own place in the list. */
const val DEFAULT_CHAT_ID = "default"

/** One conversation. Its work runs on the backend beside any other chat's. */
@Entity(tableName = "chats")
data class ChatEntity(
    /** Chosen on the phone (a UUID), so a chat can be started offline; the backend creates its side on first use. */
    @PrimaryKey val id: String,
    /** The first thing the user asked. Empty until then. */
    val title: String,
    val createdAtMillis: Long,
    /** The last message in either direction; the list is ordered by it. */
    val updatedAtMillis: Long,
)

/** A chat as the list needs it: its last words and what its work is doing. */
data class ChatSummaryRow(
    val id: String,
    val title: String,
    val updatedAtMillis: Long,
    val lastText: String?,
    /** The status of the newest task card in the chat, if it has any. */
    val taskStatus: String?,
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    /** Client-generated, also used as the Idempotency-Key when the message is sent, so retries are safe. */
    @PrimaryKey val id: String,
    val sender: String,
    val text: String,
    val sendState: String,
    val createdAtMillis: Long,
    // Task card fields. Null for plain text messages.
    val taskTitle: String? = null,
    val taskStatus: String? = null,
    val taskStep: String? = null,
    /** Which chat the message belongs to. Messages from before there were chats are in [DEFAULT_CHAT_ID]. */
    @ColumnInfo(defaultValue = DEFAULT_CHAT_ID) val chatId: String = DEFAULT_CHAT_ID,
    // A button under Pambi's message that opens a link: the merchant's app on its cart, a review or a take-over.
    val linkUrl: String? = null,
    val linkLabel: String? = null,
    /** "app", "review" or "takeover"; unknown values are shown as a plain link, and old "secure" ones not at all. */
    val linkKind: String? = null,
    /** The merchant's Android app the link opens in, e.g. com.grofers.customerapp; null for none. */
    val linkPackage: String? = null,
    /** The backend's id of the task this message is part of, so its activity can be shown with it. */
    val taskRef: String? = null,
    /** Who wrote it, for a [SenderValue.HELPER] message: the helper's name ("From Riya"). Null otherwise. */
    val senderName: String? = null,
    /**
     * Documents the user attached to their message, as JSON: each saved file's backend id, name, type and size.
     * Never the contents (those were uploaded and are not kept on the phone). Null for none.
     */
    val attachments: String? = null,
)
