package com.pambilabs.core.data.chat

import com.pambilabs.core.data.voice.Recording
import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    /** The chats, the most recently used first, each with what its work is doing. Works offline. */
    fun chats(): Flow<List<ChatSummary>>

    /** One chat's conversation, oldest first. The local database is the source of truth, so this works offline. */
    fun messages(chatId: String): Flow<List<ChatMessage>>

    /** Every step of every task in a chat, ordered by task and then by position. Works offline. */
    fun activity(chatId: String): Flow<List<TaskStep>>

    /** Fetches a task's steps again, for one whose activity was missed (the app was closed while it ran). */
    suspend fun refreshActivity(taskId: String)

    /**
     * Saves the message to the outbox immediately and sends it as soon as there is a connection. [attachments] are
     * documents already saved to the user's files; they go with the message and show on its bubble.
     */
    suspend fun send(
        chatId: String,
        text: String,
        attachments: List<ChatAttachment> = emptyList(),
    )

    /**
     * Removes a chat from the phone and the backend. It cannot be removed while something is still being done in it:
     * [DeleteResult.Busy], and the chat stays.
     */
    suspend fun deleteChat(chatId: String): DeleteResult

    /** Tells the repository which chat is on screen, so only its replies are spoken. Null when none is. */
    fun setActiveChat(chatId: String?)

    /**
     * Sends a recording now. It is not kept for later: a recording is not saved on the phone, so with no connection
     * the user is told and records again.
     */
    suspend fun sendVoice(
        chatId: String,
        recording: Recording,
        attachments: List<ChatAttachment> = emptyList(),
    ): SendResult

    /** Stops a spoken reply that is still playing, for example when the user starts to speak. */
    fun stopSpeaking()

    /** True while a spoken reply is playing, so a screen can say "Pambi is speaking". */
    val speaking: Flow<Boolean>

    /** Says the last spoken reply of the chat on screen again. False when there is none to repeat. */
    suspend fun repeatLastSpoken(): Boolean

    /** Puts a failed message back in the outbox. */
    suspend fun retry(messageId: String)

    /**
     * Stops a running task, named by the backend's task id (the id its steps carry). Works before Pambi has sent any
     * reply for the task. A task that has already ended counts as stopped.
     */
    suspend fun stopTask(taskId: String): SendResult
}

enum class DeleteResult {
    Deleted,

    /** A task is still running in the chat; cancel it first. */
    Busy,

    /** No connection, so the backend could not be told. Try again. */
    Offline,
}
