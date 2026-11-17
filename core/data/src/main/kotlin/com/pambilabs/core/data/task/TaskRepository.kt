package com.pambilabs.core.data.task

import com.pambilabs.core.data.chat.SendResult
import kotlinx.coroutines.flow.Flow

interface TaskRepository {
    /** Live view of one task. Null while unknown. Works offline from the local database. */
    fun task(taskId: String): Flow<TaskDetail?>

    suspend fun chooseOption(
        taskId: String,
        optionId: String,
    ): SendResult

    /** Sends the user's approval with the device signature (Base64) over [ApprovalRequest.signingPayload]. */
    suspend fun approve(
        taskId: String,
        approvalId: String,
        signatureBase64: String,
    ): SendResult

    suspend fun cancel(taskId: String): SendResult
}
