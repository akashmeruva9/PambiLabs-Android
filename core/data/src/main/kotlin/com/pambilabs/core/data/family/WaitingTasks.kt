package com.pambilabs.core.data.family

import com.pambilabs.core.data.task.TaskPrompt
import com.pambilabs.core.data.task.decodePrompt
import com.pambilabs.core.database.TaskDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A task waiting for the user, from what is kept on the phone. */
data class WaitingTask(
    /** The app's id for the task (its card's message id): the approval screen opens by it. */
    val taskId: String,
    val chatId: String,
    /** The backend's id, to ask family about this task; null when unknown. */
    val backendTaskId: String?,
    val title: String,
    /** True when it waits for the user to approve a payment (the approval screen); otherwise the chat. */
    val isApproval: Boolean,
)

interface WaitingTasksRepository {
    /** Newest first. Works offline. */
    fun waiting(): Flow<List<WaitingTask>>

    /** The backend's id of a task the app knows by [taskId]. */
    suspend fun backendTaskId(taskId: String): String?
}

internal class RoomWaitingTasksRepository(
    private val dao: TaskDao,
) : WaitingTasksRepository {
    override fun waiting(): Flow<List<WaitingTask>> =
        dao.observeWaiting().map { rows ->
            rows.map {
                WaitingTask(
                    taskId = it.id,
                    chatId = it.chatId,
                    backendTaskId = it.taskRef,
                    title = it.title,
                    isApproval = decodePrompt(it.promptJson) is TaskPrompt.Approval,
                )
            }
        }

    override suspend fun backendTaskId(taskId: String): String? = dao.taskRef(taskId)
}
