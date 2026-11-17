package com.pambilabs.core.data.chat

import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    /** The whole conversation, oldest first. The local database is the source of truth, so this works offline. */
    fun messages(): Flow<List<ChatMessage>>

    /** Saves the message to the outbox immediately and sends it as soon as there is a connection. */
    suspend fun send(text: String)

    /** Puts a failed message back in the outbox. */
    suspend fun retry(messageId: String)
}
