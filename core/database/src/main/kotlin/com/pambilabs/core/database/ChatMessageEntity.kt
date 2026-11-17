package com.pambilabs.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Stored as strings so adding a value later never breaks old rows. Unknown values are tolerated on read. */
object SenderValue {
    const val USER = "user"
    const val PAMBI = "pambi"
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
)
