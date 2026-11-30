package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.data.task.encode
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.data.voice.SpeakReplies
import com.pambilabs.core.database.ActivityStepDao
import com.pambilabs.core.database.ChatEntity
import com.pambilabs.core.database.ChatMessageDao
import com.pambilabs.core.database.ChatMessageEntity
import com.pambilabs.core.database.DEFAULT_CHAT_ID
import com.pambilabs.core.database.SendStateValue
import com.pambilabs.core.database.SenderValue
import com.pambilabs.core.database.TaskDao
import com.pambilabs.core.database.TaskEntity
import com.pambilabs.core.database.TaskStatusValue
import com.pambilabs.core.database.TaskStepEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val activityDao: ActivityStepDao,
    private val remote: ChatRemote,
    private val player: AudioPlayer,
    private val speakReplies: SpeakReplies,
    network: NetworkMonitor,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val newId: () -> String,
    /** False while the bubble speaks for Pambi instead (the app is not in front and the bubble is on). */
    private val appMaySpeak: suspend () -> Boolean = { true },
) : ChatRepository {
    private val flushLock = Mutex()

    private companion object {
        const val MAX_TITLE = 60
        const val FIRST_RETRY_MS = 2_000L
        const val LONGEST_RETRY_MS = 30_000L
    }

    private var retryJob: Job? = null
    private var retryDelayMs = FIRST_RETRY_MS

    /**
     * The phone can be online while our server is not reachable (a bad moment on the road, a restart). Without this a
     * message would wait until the network changed, and sit at "waiting" for good. Tries again with a growing pause.
     */
    private fun scheduleRetry() {
        if (retryJob?.isActive == true) return
        val pause = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(LONGEST_RETRY_MS)
        retryJob =
            scope.launch {
                delay(pause)
                retryJob = null
                flushOutbox()
            }
    }

    @Volatile
    private var online = false

    init {
        scope.launch {
            // The conversation from before there were chats keeps its place in the list.
            dao.lastActivity(DEFAULT_CHAT_ID)?.let {
                dao.insertChatIfMissing(
                    ChatEntity(DEFAULT_CHAT_ID, title = "", createdAtMillis = it, updatedAtMillis = it),
                )
                // It was never titled: call it what the user first asked.
                dao.firstUserText(DEFAULT_CHAT_ID)?.let { first ->
                    dao.setTitleIfEmpty(DEFAULT_CHAT_ID, first.take(MAX_TITLE))
                }
            }
            dao.resetInterruptedSends()
            network.isOnline.collect { isOnline ->
                online = isOnline
                if (isOnline) flushOutbox()
            }
        }
        scope.launch { remote.events.collect(::apply) }
    }

    @Volatile
    private var activeChat: String? = null

    private val speakingNow = MutableStateFlow(false)
    override val speaking: Flow<Boolean> = speakingNow.asStateFlow()

    /** The last reply said out loud in the chat on screen, kept in memory only, so "Repeat" can say it again. */
    @Volatile
    private var lastSpoken: Pair<String, RemoteEvent.Spoken>? = null

    override suspend fun repeatLastSpoken(): Boolean {
        val (chat, spoken) = lastSpoken ?: return false
        if (chat != activeChat) return false
        say(spoken)
        return true
    }

    private suspend fun say(spoken: RemoteEvent.Spoken) {
        speakingNow.value = true
        try {
            player.play(spoken.audio, spoken.mimeType)
        } finally {
            speakingNow.value = false
        }
    }

    override fun chats(): Flow<List<ChatSummary>> =
        dao.observeChats().map { rows ->
            rows.map {
                ChatSummary(it.id, it.title, it.lastText, it.taskStatus?.toTaskStatus(), it.updatedAtMillis)
            }
        }

    override fun messages(chatId: String): Flow<List<ChatMessage>> =
        dao.observe(chatId).map { rows -> rows.map { it.toModel() } }

    override fun activity(chatId: String): Flow<List<TaskStep>> =
        activityDao.observe(chatId).map { rows -> rows.map { it.toModel() } }

    override suspend fun refreshActivity(taskId: String) {
        val steps = remote.steps(taskId) ?: return
        if (steps.isNotEmpty()) activityDao.upsert(steps.map { it.toEntity() })
    }

    override fun setActiveChat(chatId: String?) {
        activeChat = chatId
    }

    override suspend fun send(
        chatId: String,
        text: String,
        attachments: List<ChatAttachment>,
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val now = clock()
        // A chat is listed from its first message, titled by what was asked.
        dao.insertChatIfMissing(ChatEntity(chatId, title = "", createdAtMillis = now, updatedAtMillis = now))
        dao.setTitleIfEmpty(chatId, trimmed.take(MAX_TITLE))
        dao.touchChat(chatId, now)
        dao.upsert(
            ChatMessageEntity(
                id = newId(),
                sender = SenderValue.USER,
                text = trimmed,
                sendState = SendStateValue.PENDING,
                createdAtMillis = now,
                chatId = chatId,
                attachments = encodeAttachments(attachments.take(MAX_ATTACHMENTS)),
            ),
        )
        flushOutbox()
    }

    override suspend fun deleteChat(chatId: String): DeleteResult {
        when (remote.deleteChat(chatId)) {
            SendResult.Delivered -> Unit
            SendResult.Rejected -> return DeleteResult.Busy
            SendResult.Retryable -> return DeleteResult.Offline
        }
        dao.deleteTasksOf(chatId)
        activityDao.deleteChat(chatId)
        dao.deleteMessages(chatId)
        dao.deleteChat(chatId)
        return DeleteResult.Deleted
    }

    override fun stopSpeaking() = player.stop()

    override suspend fun sendVoice(
        chatId: String,
        recording: Recording,
        attachments: List<ChatAttachment>,
    ): SendResult {
        // The id is the idempotency key; a recording is sent once, so a fresh one each time is right.
        val sent = attachments.take(MAX_ATTACHMENTS)
        val id = newId()
        val result = remote.sendVoice(id, recording.bytes, recording.mimeType, chatId, sent.map { it.id })
        if (result == SendResult.Delivered) {
            val now = clock()
            dao.insertChatIfMissing(ChatEntity(chatId, title = "", createdAtMillis = now, updatedAtMillis = now))
            dao.touchChat(chatId, now)
            // The words come back from the backend as "I heard: ..."; the documents sent with them show here.
            if (sent.isNotEmpty()) {
                dao.upsert(
                    ChatMessageEntity(
                        id = id,
                        sender = SenderValue.USER,
                        text = "",
                        sendState = SendStateValue.SENT,
                        createdAtMillis = now,
                        chatId = chatId,
                        attachments = encodeAttachments(sent),
                    ),
                )
            }
        }
        return result
    }

    override suspend fun stopTask(taskId: String): SendResult = remote.stopTask(taskId)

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
                val attached = decodeAttachments(message.attachments).map { it.id }
                when (remote.send(message.id, message.text, message.chatId, attached)) {
                    SendResult.Delivered -> {
                        dao.setSendState(message.id, SendStateValue.SENT)
                        retryDelayMs = FIRST_RETRY_MS
                    }

                    SendResult.Rejected -> {
                        dao.setSendState(message.id, SendStateValue.FAILED)
                    }

                    SendResult.Retryable -> {
                        // Keep order: stop here and try again on the next flush.
                        dao.setSendState(message.id, SendStateValue.PENDING)
                        scheduleRetry()
                        return
                    }
                }
            }
        }
    }

    private suspend fun apply(event: RemoteEvent) {
        when (event) {
            is RemoteEvent.NewMessage -> {
                // A reply for a chat this phone has not seen (started on another device) makes its entry.
                dao.insertChatIfMissing(
                    ChatEntity(
                        event.chatId,
                        title = "",
                        createdAtMillis = event.atMillis,
                        updatedAtMillis = event.atMillis,
                    ),
                )
                dao.touchChat(event.chatId, event.atMillis)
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
                        chatId = event.chatId,
                        linkUrl = event.linkUrl,
                        linkLabel = event.linkLabel,
                        linkKind = event.linkKind,
                        linkPackage = event.linkPackage,
                        taskRef = event.taskRef,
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

            is RemoteEvent.HelperReply -> {
                dao.insertChatIfMissing(
                    ChatEntity(
                        event.chatId,
                        title = "",
                        createdAtMillis = event.atMillis,
                        updatedAtMillis = event.atMillis,
                    ),
                )
                dao.touchChat(event.chatId, event.atMillis)
                dao.upsert(
                    ChatMessageEntity(
                        id = event.id,
                        sender = SenderValue.HELPER,
                        text = event.text,
                        sendState = SendStateValue.SENT,
                        createdAtMillis = event.atMillis,
                        chatId = event.chatId,
                        senderName = event.name,
                    ),
                )
            }

            is RemoteEvent.Step -> {
                activityDao.upsert(listOf(event.step.toEntity()))
            }

            is RemoteEvent.Spoken -> {
                // The text is already on screen. Say it as well, unless the user turned that off, and only
                // for the chat the user is looking at: another chat's reply is for later. With the app out of sight
                // and the bubble on, the bubble speaks instead, so the user never hears Pambi twice.
                if (event.chatId == activeChat && speakReplies.isEnabled() && appMaySpeak()) {
                    lastSpoken = event.chatId to event
                    say(event)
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
