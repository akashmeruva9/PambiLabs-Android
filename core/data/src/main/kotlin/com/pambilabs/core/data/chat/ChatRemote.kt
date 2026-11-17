package com.pambilabs.core.data.chat

import com.pambilabs.core.data.task.TaskPrompt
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

    suspend fun send(
        messageId: String,
        text: String,
    ): SendResult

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
}
