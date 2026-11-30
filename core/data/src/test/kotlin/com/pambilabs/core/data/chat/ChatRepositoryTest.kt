package com.pambilabs.core.data.chat

import com.pambilabs.core.data.FakePlayer
import com.pambilabs.core.data.FakeSpeakReplies
import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.database.ActivityStepDao
import com.pambilabs.core.database.ActivityStepEntity
import com.pambilabs.core.database.ChatEntity
import com.pambilabs.core.database.ChatMessageDao
import com.pambilabs.core.database.ChatMessageEntity
import com.pambilabs.core.database.ChatSummaryRow
import com.pambilabs.core.database.SendStateValue
import com.pambilabs.core.database.SenderValue
import com.pambilabs.core.database.TaskDao
import com.pambilabs.core.database.TaskEntity
import com.pambilabs.core.database.TaskStepEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

private class InMemoryDao : ChatMessageDao {
    val rows = MutableStateFlow<List<ChatMessageEntity>>(emptyList())

    val chatRows = MutableStateFlow<List<ChatEntity>>(emptyList())
    val deletedTasksOf = mutableListOf<String>()

    override fun observe(chatId: String): Flow<List<ChatMessageEntity>> =
        rows.map { all ->
            all.filter { it.chatId == chatId }.sortedWith(compareBy({ r -> r.createdAtMillis }, { r -> r.id }))
        }

    override fun observeChats(): Flow<List<ChatSummaryRow>> =
        combine(rows, chatRows) { messages, chats ->
            chats
                .map { c ->
                    val mine =
                        messages.filter { it.chatId == c.id }.sortedWith(
                            compareBy({ it.createdAtMillis }, { it.id }),
                        )
                    ChatSummaryRow(
                        c.id,
                        c.title,
                        c.updatedAtMillis,
                        mine.lastOrNull()?.text,
                        mine.lastOrNull { it.taskStatus != null }?.taskStatus,
                    )
                }.sortedWith(compareByDescending<ChatSummaryRow> { it.updatedAtMillis }.thenByDescending { it.id })
        }

    override suspend fun insertChatIfMissing(chat: ChatEntity) {
        if (chatRows.value.none { it.id == chat.id }) chatRows.value = chatRows.value + chat
    }

    override suspend fun touchChat(
        id: String,
        atMillis: Long,
    ) {
        chatRows.value = chatRows.value.map { if (it.id == id) it.copy(updatedAtMillis = atMillis) else it }
    }

    override suspend fun setTitleIfEmpty(
        id: String,
        title: String,
    ) {
        chatRows.value = chatRows.value.map { if (it.id == id && it.title.isEmpty()) it.copy(title = title) else it }
    }

    override suspend fun messageCount(chatId: String) = rows.value.count { it.chatId == chatId }

    override suspend fun firstUserText(chatId: String) =
        rows.value
            .filter { it.chatId == chatId && it.sender == SenderValue.USER }
            .minWithOrNull(compareBy({ it.createdAtMillis }, { it.id }))
            ?.text

    override suspend fun lastActivity(chatId: String) =
        rows.value.filter { it.chatId == chatId }.maxOfOrNull { it.createdAtMillis }

    override suspend fun deleteTasksOf(chatId: String) {
        deletedTasksOf += chatId
    }

    override suspend fun deleteMessages(chatId: String) {
        rows.value = rows.value.filterNot { it.chatId == chatId }
    }

    override suspend fun deleteChat(chatId: String) {
        chatRows.value = chatRows.value.filterNot { it.id == chatId }
    }

    override suspend fun clearChats() {
        chatRows.value = emptyList()
    }

    override suspend fun upsert(message: ChatMessageEntity) {
        rows.value = rows.value.filterNot { it.id == message.id } + message
    }

    override suspend fun get(id: String) = rows.value.firstOrNull { it.id == id }

    override suspend fun setSendState(
        id: String,
        state: String,
    ) {
        rows.value = rows.value.map { if (it.id == id) it.copy(sendState = state) else it }
    }

    override suspend fun updateTask(
        id: String,
        status: String,
        step: String?,
    ) {
        rows.value = rows.value.map { if (it.id == id) it.copy(taskStatus = status, taskStep = step) else it }
    }

    override suspend fun outbox() =
        rows.value
            .filter {
                it.sender == SenderValue.USER &&
                    it.sendState in listOf(SendStateValue.PENDING, SendStateValue.SENDING)
            }.sortedWith(compareBy({ it.createdAtMillis }, { it.id }))

    override suspend fun resetInterruptedSends() {
        rows.value =
            rows.value.map {
                if (it.sendState == SendStateValue.SENDING) it.copy(sendState = SendStateValue.PENDING) else it
            }
    }

    override suspend fun clear() {
        rows.value = emptyList()
    }
}

private class InMemoryTaskDao : TaskDao {
    val tasks = MutableStateFlow<List<TaskEntity>>(emptyList())
    val steps = MutableStateFlow<List<TaskStepEntity>>(emptyList())

    override fun observeTask(id: String) = tasks.map { list -> list.firstOrNull { it.id == id } }

    override fun observeSteps(id: String) = steps.map { list -> list.filter { it.taskId == id } }

    override suspend fun upsertTask(task: TaskEntity) {
        tasks.value = tasks.value.filterNot { it.id == task.id } + task
    }

    override suspend fun getTask(id: String) = tasks.value.firstOrNull { it.id == id }

    override suspend fun update(
        id: String,
        status: String,
        promptJson: String?,
        atMillis: Long,
    ) {
        tasks.value =
            tasks.value.map {
                if (it.id == id) it.copy(status = status, promptJson = promptJson, updatedAtMillis = atMillis) else it
            }
    }

    override suspend fun insertStep(step: TaskStepEntity) {
        steps.value = steps.value + step
    }

    override fun observeWaiting() = flowOf(emptyList<com.pambilabs.core.database.WaitingTaskRow>())

    override suspend fun taskRef(id: String): String? = null
}

private class FakeNetwork(
    initial: Boolean,
) : NetworkMonitor {
    val online = MutableStateFlow(initial)
    override val isOnline: Flow<Boolean> = online
}

private class ScriptedRemote : ChatRemote {
    val sent = mutableListOf<String>()
    var results: MutableList<SendResult> = mutableListOf()
    val incoming = MutableSharedFlow<RemoteEvent>(extraBufferCapacity = 8)
    override val events: Flow<RemoteEvent> = incoming

    val chatsSentTo = mutableListOf<String>()
    val attachedSent = mutableListOf<List<String>>()
    val deletedChats = mutableListOf<String>()
    var deleteResult: SendResult = SendResult.Delivered

    override suspend fun deleteChat(chatId: String): SendResult {
        deletedChats += chatId
        return deleteResult
    }

    override suspend fun send(
        messageId: String,
        text: String,
        chatId: String,
        attachmentIds: List<String>,
    ): SendResult {
        chatsSentTo += chatId
        attachedSent += attachmentIds
        sent += text
        return if (results.isEmpty()) SendResult.Delivered else results.removeAt(0)
    }

    override suspend fun sendVoice(
        messageId: String,
        audio: ByteArray,
        mimeType: String,
        chatId: String,
        attachmentIds: List<String>,
    ): SendResult {
        attachedSent += attachmentIds
        sent += "voice:$mimeType:${audio.size}"
        return if (results.isEmpty()) SendResult.Delivered else results.removeAt(0)
    }

    override suspend fun chooseOption(
        taskId: String,
        optionId: String,
    ) = SendResult.Delivered

    override suspend fun approve(
        taskId: String,
        approvalId: String,
        signatureBase64: String,
    ) = SendResult.Delivered

    override suspend fun cancelTask(taskId: String) = SendResult.Delivered

    override suspend fun stopTask(serverTaskId: String) = SendResult.Delivered

    var steps: List<TaskStep>? = null

    override suspend fun steps(taskId: String) = steps
}

/** Keyed by (task, seq) like the real table, so a step sent again replaces the earlier one. */
private class InMemoryActivityDao : ActivityStepDao {
    val rows = MutableStateFlow<List<ActivityStepEntity>>(emptyList())

    override fun observe(chatId: String): Flow<List<ActivityStepEntity>> =
        rows.map { all -> all.filter { it.chatId == chatId }.sortedWith(compareBy({ it.taskId }, { it.seq })) }

    override suspend fun upsert(steps: List<ActivityStepEntity>) {
        val replaced = steps.map { it.taskId to it.seq }.toSet()
        rows.value = rows.value.filterNot { (it.taskId to it.seq) in replaced } + steps
    }

    override suspend fun deleteChat(chatId: String) {
        rows.value = rows.value.filterNot { it.chatId == chatId }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRepositoryTest {
    private val dao = InMemoryDao()
    private val taskDao = InMemoryTaskDao()
    private val activityDao = InMemoryActivityDao()
    private val remote = ScriptedRemote()
    private var ids = 0
    private var now = 0L
    private val player = FakePlayer()
    private val speakReplies = FakeSpeakReplies()
    private var appMaySpeak = true

    private fun TestScope.repository(network: FakeNetwork) =
        OfflineFirstChatRepository(
            dao = dao,
            taskDao = taskDao,
            activityDao = activityDao,
            remote = remote,
            player = player,
            speakReplies = speakReplies,
            network = network,
            scope = backgroundScope,
            clock = { ++now },
            newId = { "m${++ids}" },
            appMaySpeak = { appMaySpeak },
        )

    private suspend fun OfflineFirstChatRepository.states() =
        messages(DEFAULT_CHAT).first().map {
            it.text to
                it.sendState
        }

    @Test
    fun `message sent offline is saved as pending and not delivered`() =
        runTest {
            val repo = repository(FakeNetwork(initial = false))
            runCurrent()

            repo.send(DEFAULT_CHAT, "Order food")

            assertEquals(listOf("Order food" to SendState.Pending), repo.states())
            assertEquals(emptyList<String>(), remote.sent)
        }

    @Test
    fun `outbox is delivered in order when the connection returns`() =
        runTest {
            val network = FakeNetwork(initial = false)
            val repo = repository(network)
            runCurrent()
            repo.send(DEFAULT_CHAT, "first")
            repo.send(DEFAULT_CHAT, "second")

            network.online.value = true
            runCurrent()

            assertEquals(listOf("first", "second"), remote.sent)
            assertEquals(listOf("first" to SendState.Sent, "second" to SendState.Sent), repo.states())
        }

    @Test
    fun `online send is delivered immediately`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            repo.send(DEFAULT_CHAT, "Book a bus")

            assertEquals(listOf("Book a bus" to SendState.Sent), repo.states())
        }

    @Test
    fun `blank messages are ignored and text is trimmed`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            repo.send(DEFAULT_CHAT, "   ")
            repo.send(DEFAULT_CHAT, "  hi  ")

            assertEquals(listOf("hi" to SendState.Sent), repo.states())
        }

    @Test
    fun `a retryable failure keeps the message pending and preserves order`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            remote.results = mutableListOf(SendResult.Retryable)

            repo.send(DEFAULT_CHAT, "first")

            assertEquals(listOf("first" to SendState.Pending), repo.states())
        }

    @Test
    fun `a rejected message is marked failed and can be retried`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            remote.results = mutableListOf(SendResult.Rejected)

            repo.send(DEFAULT_CHAT, "bad")
            assertEquals(listOf("bad" to SendState.Failed), repo.states())

            repo.retry("m1")
            assertEquals(listOf("bad" to SendState.Sent), repo.states())
        }

    @Test
    fun `a recording is sent at once and not kept for later`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            val recording = Recording(ByteArray(4), "audio/mp4", 2_000)

            assertEquals(SendResult.Delivered, repo.sendVoice(DEFAULT_CHAT, recording))
            remote.results += SendResult.Retryable
            assertEquals(SendResult.Retryable, repo.sendVoice(DEFAULT_CHAT, recording))

            assertEquals(listOf("voice:audio/mp4:4", "voice:audio/mp4:4"), remote.sent)
            // Nothing was put in the outbox or the conversation.
            assertEquals(emptyList<ChatMessage>(), repo.messages(DEFAULT_CHAT).first())
        }

    @Test
    fun `attached documents are sent with the message by id, and kept on its bubble across the outbox`() =
        runTest {
            val network = FakeNetwork(initial = false)
            val repo = repository(network)
            runCurrent()
            val bill = ChatAttachment("file-1", "bill.pdf", "application/pdf", 2_048)
            val photo = ChatAttachment("file-2", "aadhaar.jpg", "image/jpeg", null)

            repo.send(DEFAULT_CHAT, "Attach these to my complaint", listOf(bill, photo))
            assertEquals(
                listOf(bill, photo),
                repo
                    .messages(DEFAULT_CHAT)
                    .first()
                    .single()
                    .attachments,
            )

            network.online.value = true
            runCurrent()
            assertEquals(listOf(listOf("file-1", "file-2")), remote.attachedSent)
            assertEquals(
                listOf(bill, photo),
                repo
                    .messages(DEFAULT_CHAT)
                    .first()
                    .single()
                    .attachments,
            )
        }

    @Test
    fun `a recording with documents shows them on a bubble of its own once delivered`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            val bill = ChatAttachment("file-1", "bill.pdf", "application/pdf", 2_048)

            assertEquals(
                SendResult.Delivered,
                repo.sendVoice(DEFAULT_CHAT, Recording(ByteArray(8), "audio/mp4", 2_000), listOf(bill)),
            )

            assertEquals(listOf(listOf("file-1")), remote.attachedSent)
            val shown = repo.messages(DEFAULT_CHAT).first().single()
            assertEquals(Sender.User, shown.sender)
            assertEquals(listOf(bill), shown.attachments)
        }

    @Test
    fun `stored attachments that cannot be read are dropped, not a crash`() {
        assertEquals(emptyList<ChatAttachment>(), decodeAttachments("not json"))
        assertEquals(emptyList<ChatAttachment>(), decodeAttachments(null))
        val one = listOf(ChatAttachment("file-1", "a.pdf", "application/pdf", 1))
        assertEquals(one, decodeAttachments(encodeAttachments(one)))
        assertNull(encodeAttachments(emptyList()))
    }

    @Test
    fun `a spoken reply is played, unless the user turned that off`() =
        runTest {
            repository(FakeNetwork(initial = true)).setActiveChat(DEFAULT_CHAT)
            runCurrent()

            remote.incoming.emit(RemoteEvent.Spoken(ByteArray(7), "audio/wav"))
            runCurrent()
            assertEquals(listOf(7 to "audio/wav"), player.played)

            speakReplies.on = false
            remote.incoming.emit(RemoteEvent.Spoken(ByteArray(9), "audio/wav"))
            runCurrent()
            assertEquals(1, player.played.size)
        }

    @Test
    fun `a spoken reply is not played while the bubble speaks for Pambi`() =
        runTest {
            repository(FakeNetwork(initial = true)).setActiveChat(DEFAULT_CHAT)
            runCurrent()

            appMaySpeak = false
            remote.incoming.emit(RemoteEvent.Spoken(ByteArray(7), "audio/wav"))
            runCurrent()
            assertEquals(0, player.played.size)

            appMaySpeak = true
            remote.incoming.emit(RemoteEvent.Spoken(ByteArray(9), "audio/wav"))
            runCurrent()
            assertEquals(1, player.played.size)
        }

    @Test
    fun `stopping speech stops the player`() =
        runTest {
            repository(FakeNetwork(initial = true)).stopSpeaking()

            assertEquals(1, player.stops)
        }

    @Test
    fun `retry ignores messages that did not fail`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            repo.send(DEFAULT_CHAT, "ok")

            repo.retry("m1")

            assertEquals(listOf("ok"), remote.sent)
        }

    @Test
    fun `interrupted sends are put back in the outbox on start`() =
        runTest {
            dao.upsert(
                ChatMessageEntity("old", SenderValue.USER, "stuck", SendStateValue.SENDING, createdAtMillis = 1),
            )

            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            assertEquals(listOf("stuck" to SendState.Sent), repo.states())
        }

    @Test
    fun `pambi replies and task progress from the server are stored`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            remote.incoming.emit(
                RemoteEvent.NewMessage("p1", "On it", TaskCard("Book a bus", TaskStatus.Working, "Searching…"), 10),
            )
            runCurrent()
            remote.incoming.emit(RemoteEvent.TaskProgress("p1", TaskStatus.Done, "Found 5 buses"))
            runCurrent()

            val message = repo.messages(DEFAULT_CHAT).first().single()
            assertEquals(Sender.Pambi, message.sender)
            assertEquals(TaskStatus.Done, message.task?.status)
            assertEquals("Found 5 buses", message.task?.currentStep)
        }

    @Test
    fun `plain pambi messages have no task card`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            remote.incoming.emit(RemoteEvent.NewMessage("p1", "Hello", null, 10))
            runCurrent()

            assertNull(
                repo
                    .messages(DEFAULT_CHAT)
                    .first()
                    .single()
                    .task,
            )
        }

    @Test
    fun `a task from the server creates a task record with its first step`() =
        runTest {
            repository(FakeNetwork(initial = true))
            runCurrent()

            remote.incoming.emit(
                RemoteEvent.NewMessage("t1", "On it", TaskCard("Book a bus", TaskStatus.Working, "Searching…"), 10),
            )
            runCurrent()

            assertEquals("Book a bus", taskDao.getTask("t1")?.title)
            assertEquals(listOf("Searching…"), taskDao.steps.value.map { it.text })
        }

    @Test
    fun `task progress appends a step and stores what the task is waiting for`() =
        runTest {
            repository(FakeNetwork(initial = true))
            runCurrent()
            remote.incoming.emit(
                RemoteEvent.NewMessage("t1", "On it", TaskCard("Book a bus", TaskStatus.Working, "Searching…"), 10),
            )
            runCurrent()

            val prompt =
                com.pambilabs.core.data.task.TaskPrompt
                    .Choice("Which?", emptyList())
            remote.incoming.emit(RemoteEvent.TaskProgress("t1", TaskStatus.NeedsYou, "Pick one", prompt))
            runCurrent()

            val task = taskDao.getTask("t1")
            assertEquals("needs_you", task?.status)
            assertEquals(true, task?.promptJson?.contains("choice"))
            assertEquals(listOf("Searching…", "Pick one"), taskDao.steps.value.map { it.text })
        }

    @Test
    fun `chats keep their own messages, and each is listed with its title and last words`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            repo.send("chat-a", "order biryani from Imperio")
            repo.send("chat-b", "book a bus to Pune")
            repo.send("chat-a", "no onions")

            assertEquals(
                listOf("order biryani from Imperio", "no onions"),
                repo.messages("chat-a").first().map { it.text },
            )
            assertEquals(listOf("book a bus to Pune"), repo.messages("chat-b").first().map { it.text })
            assertEquals(
                listOf("chat-a", "chat-b", "chat-a"),
                remote.chatsSentTo,
                "in the order written, each to its own chat",
            )

            val list = repo.chats().first()
            assertEquals(listOf("chat-a", "chat-b"), list.map { it.id }, "the most recently used first")
            assertEquals("order biryani from Imperio", list[0].title)
            assertEquals("no onions", list[0].lastText)
            assertEquals("book a bus to Pune", list[1].title)
        }

    @Test
    fun `a reply lands in its own chat, and work going on in the background shows in the list`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            repo.send("chat-a", "order food")
            repo.send("chat-b", "hello")

            remote.incoming.emit(
                RemoteEvent.NewMessage(
                    id = "srv-1",
                    text = "Looking for biryani",
                    task = TaskCard("order food", TaskStatus.Working, null),
                    atMillis = 5_000,
                    chatId = "chat-a",
                ),
            )
            runCurrent()

            assertEquals(listOf("order food", "Looking for biryani"), repo.messages("chat-a").first().map { it.text })
            assertEquals(listOf("hello"), repo.messages("chat-b").first().map { it.text })
            val list = repo.chats().first().associateBy { it.id }
            assertEquals(TaskStatus.Working, list.getValue("chat-a").status)
            assertNull(list.getValue("chat-b").status)

            remote.incoming.emit(RemoteEvent.TaskProgress("srv-1", TaskStatus.NeedsYou, step = null))
            runCurrent()
            assertEquals(
                TaskStatus.NeedsYou,
                repo
                    .chats()
                    .first()
                    .first { it.id == "chat-a" }
                    .status,
            )
        }

    @Test
    fun `a reply for a chat started on another device makes its entry in the list`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            remote.incoming.emit(
                RemoteEvent.NewMessage("srv-9", "Done!", task = null, atMillis = 9_000, chatId = "elsewhere"),
            )
            runCurrent()

            val chat = repo.chats().first().single()
            assertEquals("elsewhere", chat.id)
            assertEquals("", chat.title)
            assertEquals("Done!", chat.lastText)
        }

    @Test
    fun `only the chat on screen is read aloud`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            repo.setActiveChat("chat-a")

            remote.incoming.emit(RemoteEvent.Spoken(ByteArray(3), "audio/mpeg", chatId = "chat-b"))
            runCurrent()
            assertEquals(0, player.played.size, "a reply for another chat waits for the user to open it")

            remote.incoming.emit(RemoteEvent.Spoken(ByteArray(4), "audio/mpeg", chatId = "chat-a"))
            runCurrent()
            assertEquals(listOf(4 to "audio/mpeg"), player.played)

            repo.setActiveChat(null)
            remote.incoming.emit(RemoteEvent.Spoken(ByteArray(5), "audio/mpeg", chatId = "chat-a"))
            runCurrent()
            assertEquals(1, player.played.size)
        }

    @Test
    fun `deleting a chat removes it here once the backend agrees, and not while its work is running`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            repo.send("chat-a", "order food")
            repo.send("chat-b", "hello")

            remote.deleteResult = SendResult.Rejected
            assertEquals(DeleteResult.Busy, repo.deleteChat("chat-a"))
            assertEquals(2, repo.chats().first().size, "nothing was removed")

            remote.deleteResult = SendResult.Retryable
            assertEquals(DeleteResult.Offline, repo.deleteChat("chat-a"))
            assertEquals(2, repo.chats().first().size)

            remote.deleteResult = SendResult.Delivered
            assertEquals(DeleteResult.Deleted, repo.deleteChat("chat-a"))
            assertEquals(listOf("chat-b"), repo.chats().first().map { it.id })
            assertEquals(emptyList<ChatMessage>(), repo.messages("chat-a").first())
            assertEquals(listOf("chat-b"), repo.messages("chat-b").first().map { "chat-b" })
        }

    @Test
    fun `the conversation from before there were chats is listed, titled by what was first asked`() =
        runTest {
            dao.upsert(ChatMessageEntity("old-1", SenderValue.USER, "order my usual biryani", SendStateValue.SENT, 100))
            dao.upsert(ChatMessageEntity("old-2", SenderValue.PAMBI, "Done!", SendStateValue.SENT, 200))

            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            val chat = repo.chats().first().single()
            assertEquals("default", chat.id)
            assertEquals("order my usual biryani", chat.title)
            assertEquals("Done!", chat.lastText)
        }

    private fun step(
        seq: Int,
        kind: StepKind,
        status: StepStatus = StepStatus.Done,
        chat: String = "chat-a",
        task: String = "task-1",
    ) = TaskStep(task, chat, seq, kind, status, atMillis = seq * 1_000L, site = "blinkit.com")

    @Test
    fun `steps are kept per chat, and a step sent again replaces the earlier one`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            remote.incoming.emit(RemoteEvent.Step(step(1, StepKind.Open, StepStatus.Running)))
            remote.incoming.emit(RemoteEvent.Step(step(2, StepKind.Option)))
            remote.incoming.emit(RemoteEvent.Step(step(1, StepKind.Open, StepStatus.Done)))
            remote.incoming.emit(RemoteEvent.Step(step(1, StepKind.Plan, chat = "chat-b", task = "task-2")))
            runCurrent()

            val steps = repo.activity("chat-a").first()
            assertEquals(listOf(1 to StepStatus.Done, 2 to StepStatus.Done), steps.map { it.seq to it.status })
            assertEquals(listOf("task-2"), repo.activity("chat-b").first().map { it.taskId })
        }

    @Test
    fun `a task's steps are rebuilt from the backend, and nothing is lost when they cannot be fetched`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            remote.incoming.emit(RemoteEvent.Step(step(1, StepKind.Plan)))
            runCurrent()

            remote.steps = null
            repo.refreshActivity("task-1")
            assertEquals(1, repo.activity("chat-a").first().size)

            remote.steps = listOf(step(1, StepKind.Plan), step(2, StepKind.Search), step(3, StepKind.Done))
            repo.refreshActivity("task-1")
            assertEquals(listOf(1, 2, 3), repo.activity("chat-a").first().map { it.seq })
        }

    @Test
    fun `a reply remembers its task, and deleting the chat removes its steps`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            remote.incoming.emit(RemoteEvent.Step(step(1, StepKind.Plan)))
            remote.incoming.emit(
                RemoteEvent.NewMessage("srv-1", "Found it", null, 5, chatId = "chat-a", taskRef = "task-1"),
            )
            runCurrent()
            assertEquals(
                "task-1",
                repo
                    .messages("chat-a")
                    .first()
                    .single()
                    .taskRef,
            )

            assertEquals(DeleteResult.Deleted, repo.deleteChat("chat-a"))
            assertEquals(emptyList<TaskStep>(), repo.activity("chat-a").first())
        }
}
