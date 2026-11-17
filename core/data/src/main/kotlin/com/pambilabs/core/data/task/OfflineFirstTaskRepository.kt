package com.pambilabs.core.data.task

import com.pambilabs.core.data.chat.ChatRemote
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.toTaskStatus
import com.pambilabs.core.database.TaskDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

internal class OfflineFirstTaskRepository
    @Inject
    constructor(
        private val dao: TaskDao,
        private val remote: ChatRemote,
    ) : TaskRepository {
        override fun task(taskId: String): Flow<TaskDetail?> =
            combine(dao.observeTask(taskId), dao.observeSteps(taskId)) { task, steps ->
                task?.let {
                    TaskDetail(
                        id = it.id,
                        title = it.title,
                        status = it.status.toTaskStatus(),
                        steps = steps.map { s -> TaskStep(s.text, s.atMillis) },
                        prompt = decodePrompt(it.promptJson),
                    )
                }
            }

        override suspend fun chooseOption(
            taskId: String,
            optionId: String,
        ): SendResult = remote.chooseOption(taskId, optionId)

        override suspend fun approve(
            taskId: String,
            approvalId: String,
            signatureBase64: String,
        ): SendResult = remote.approve(taskId, approvalId, signatureBase64)

        override suspend fun cancel(taskId: String): SendResult = remote.cancelTask(taskId)
    }
