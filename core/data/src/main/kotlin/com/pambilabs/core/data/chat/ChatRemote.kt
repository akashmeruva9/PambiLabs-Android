package com.pambilabs.core.data.chat

import com.pambilabs.core.data.task.TaskPrompt
import com.pambilabs.core.database.DEFAULT_CHAT_ID
import kotlinx.coroutines.flow.Flow

sealed interface SendResult {
    data object Delivered : SendResult

    /** Network or server trouble. Safe to try again with the same id (idempotent). */
    data object Retryable : SendResult

    /** The server will never accept this message. */
    data object Rejected : SendResult
}

/** Something Pambi did, pushed by the server (the SSE stream, later). */
sealed interface RemoteEvent {
    data class NewMessage(
        val id: String,
        val text: String,
        val task: TaskCard?,
        val atMillis: Long,
        val chatId: String = DEFAULT_CHAT_ID,
        /** The link the backend attached, raw: url, label and kind ("app", "review", "takeover"). */
        val linkUrl: String? = null,
        val linkLabel: String? = null,
        val linkKind: String? = null,
        val linkPackage: String? = null,
        /** The backend's id of the task this reply is part of, if any. */
        val taskRef: String? = null,
    ) : RemoteEvent

    /**
     * A family helper's reply to the user's request for help. It is the helper's words, shown with their name; it is
     * not Pambi's and never goes to the model.
     */
    data class HelperReply(
        val id: String,
        val text: String,
        val name: String,
        val atMillis: Long,
        val chatId: String = DEFAULT_CHAT_ID,
    ) : RemoteEvent

    /** A step of a task. The same (task, seq) arriving again replaces the earlier one. */
    data class Step(
        val step: TaskStep,
    ) : RemoteEvent

    /** A reply to say out loud. The text of the same reply has already arrived as a [NewMessage]. */
    class Spoken(
        val audio: ByteArray,
        val mimeType: String,
        val chatId: String = DEFAULT_CHAT_ID,
    ) : RemoteEvent

    /** [prompt] replaces whatever the task was waiting for; null means it is not waiting for anything. */
    data class TaskProgress(
        val messageId: String,
        val status: TaskStatus,
        val step: String?,
        val prompt: TaskPrompt? = null,
    ) : RemoteEvent
}

/** The backend as the chat sees it. [messageId] is sent as the Idempotency-Key. */
interface ChatRemote {
    val events: Flow<RemoteEvent>

    /** [attachmentIds] are saved files sent with the message (at most [MAX_ATTACHMENTS]). */
    suspend fun send(
        messageId: String,
        text: String,
        chatId: String = DEFAULT_CHAT_ID,
        attachmentIds: List<String> = emptyList(),
    ): SendResult

    /** A spoken message; the backend hears it in whatever Indian language it is in. */
    suspend fun sendVoice(
        messageId: String,
        audio: ByteArray,
        mimeType: String,
        chatId: String = DEFAULT_CHAT_ID,
        attachmentIds: List<String> = emptyList(),
    ): SendResult

    /** Removes a chat on the backend. Delivered also when it was already gone; Rejected while its work is running. */
    suspend fun deleteChat(chatId: String): SendResult

    /** All task actions are idempotent: repeating one with the same arguments changes nothing. */
    suspend fun chooseOption(
        taskId: String,
        optionId: String,
    ): SendResult

    suspend fun approve(
        taskId: String,
        approvalId: String,
        signatureBase64: String,
    ): SendResult

    suspend fun cancelTask(taskId: String): SendResult

    /** Stops a task by the backend's own task id. A task that has already ended counts as stopped. */
    suspend fun stopTask(serverTaskId: String): SendResult

    /** Every step of a backend task so far, oldest first; null when they could not be fetched. */
    suspend fun steps(taskId: String): List<TaskStep>?
}
