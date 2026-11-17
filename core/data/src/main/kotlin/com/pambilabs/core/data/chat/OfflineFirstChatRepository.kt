package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.data.task.encode
import com.pambilabs.core.database.ChatMessageDao
import com.pambilabs.core.database.ChatMessageEntity
import com.pambilabs.core.database.SendStateValue
import com.pambilabs.core.database.SenderValue
import com.pambilabs.core.database.TaskDao
import com.pambilabs.core.database.TaskEntity
import com.pambilabs.core.database.TaskStatusValue
import com.pambilabs.core.database.TaskStepEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Room is the source of truth. Sending goes through an outbox: the message is stored first, then delivered
 * when online. Delivery is idempotent (the message id is the Idempotency-Key), so retries never duplicate.
 */
internal class OfflineFirstChatRepository(
    private val dao: ChatMessageDao,
    private val taskDao: TaskDao,
    private val remote: ChatRemote,
    network: NetworkMonitor,
    scope: CoroutineScope,
    private val clock: () -> Long,
    private val newId: () -> String,
) : ChatRepository {
    private val flushLock = Mutex()

    @Volatile
    private var online = false

    init {
        scope.launch {
            dao.resetInterruptedSends()
            network.isOnline.collect { isOnline ->
                online = isOnline
                if (isOnline) flushOutbox()
            }
        }
        scope.launch { remote.events.collect(::apply) }
    }

    override fun messages(): Flow<List<ChatMessage>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    override suspend fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        dao.upsert(
            ChatMessageEntity(
                id = newId(),
                sender = SenderValue.USER,
                text = trimmed,
                sendState = SendStateValue.PENDING,
                createdAtMillis = clock(),
            ),
        )
        flushOutbox()
    }

    override suspend fun retry(messageId: String) {
        val message = dao.get(messageId) ?: return
        if (message.sendState != SendStateValue.FAILED) return
        dao.setSendState(messageId, SendStateValue.PENDING)
        flushOutbox()
    }

    private suspend fun flushOutbox() {
        if (!online) return
        flushLock.withLock {
            for (message in dao.outbox()) {
                dao.setSendState(message.id, SendStateValue.SENDING)
                when (remote.send(message.id, message.text)) {
                    SendResult.Delivered -> {
                        dao.setSendState(message.id, SendStateValue.SENT)
                    }

                    SendResult.Rejected -> {
                        dao.setSendState(message.id, SendStateValue.FAILED)
                    }

                    SendResult.Retryable -> {
                        // Keep order: stop here and try again on the next flush.
                        dao.setSendState(message.id, SendStateValue.PENDING)
                        return
                    }
                }
            }
        }
    }

    private suspend fun apply(event: RemoteEvent) {
        when (event) {
            is RemoteEvent.NewMessage -> {
                dao.upsert(
                    ChatMessageEntity(
                        id = event.id,
                        sender = SenderValue.PAMBI,
                        text = event.text,
                        sendState = SendStateValue.SENT,
                        createdAtMillis = event.atMillis,
                        taskTitle = event.task?.title,
                        taskStatus = event.task?.status?.toValue() ?: event.task?.let { TaskStatusValue.WORKING },
                        taskStep = event.task?.currentStep,
                    ),
                )
                event.task?.let { task ->
                    taskDao.upsertTask(
                        TaskEntity(event.id, task.title, task.status.toValue(), promptJson = null, clock()),
                    )
                    task.currentStep?.let {
                        taskDao.insertStep(
                            TaskStepEntity(taskId = event.id, text = it, atMillis = clock()),
                        )
                    }
                }
            }

            is RemoteEvent.TaskProgress -> {
                dao.updateTask(event.messageId, event.status.toValue(), event.step)
                if (taskDao.getTask(event.messageId) != null) {
                    taskDao.update(event.messageId, event.status.toValue(), event.prompt?.encode(), clock())
                    event.step?.let {
                        taskDao.insertStep(TaskStepEntity(taskId = event.messageId, text = it, atMillis = clock()))
                    }
                }
            }
        }
    }
}
