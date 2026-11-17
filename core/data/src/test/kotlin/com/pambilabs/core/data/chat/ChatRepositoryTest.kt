package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.NetworkMonitor
import com.pambilabs.core.database.ChatMessageDao
import com.pambilabs.core.database.ChatMessageEntity
import com.pambilabs.core.database.SendStateValue
import com.pambilabs.core.database.SenderValue
import com.pambilabs.core.database.TaskDao
import com.pambilabs.core.database.TaskEntity
import com.pambilabs.core.database.TaskStepEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

private class InMemoryDao : ChatMessageDao {
    val rows = MutableStateFlow<List<ChatMessageEntity>>(emptyList())

    override fun observeAll(): Flow<List<ChatMessageEntity>> =
        rows.map { it.sortedWith(compareBy({ r -> r.createdAtMillis }, { r -> r.id })) }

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

    override suspend fun send(
        messageId: String,
        text: String,
    ): SendResult {
        sent += text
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
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRepositoryTest {
    private val dao = InMemoryDao()
    private val taskDao = InMemoryTaskDao()
    private val remote = ScriptedRemote()
    private var ids = 0
    private var now = 0L

    private fun TestScope.repository(network: FakeNetwork) =
        OfflineFirstChatRepository(
            dao = dao,
            taskDao = taskDao,
            remote = remote,
            network = network,
            scope = backgroundScope,
            clock = { ++now },
            newId = { "m${++ids}" },
        )

    private suspend fun OfflineFirstChatRepository.states() = messages().first().map { it.text to it.sendState }

    @Test
    fun `message sent offline is saved as pending and not delivered`() =
        runTest {
            val repo = repository(FakeNetwork(initial = false))
            runCurrent()

            repo.send("Order food")

            assertEquals(listOf("Order food" to SendState.Pending), repo.states())
            assertEquals(emptyList<String>(), remote.sent)
        }

    @Test
    fun `outbox is delivered in order when the connection returns`() =
        runTest {
            val network = FakeNetwork(initial = false)
            val repo = repository(network)
            runCurrent()
            repo.send("first")
            repo.send("second")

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

            repo.send("Book a bus")

            assertEquals(listOf("Book a bus" to SendState.Sent), repo.states())
        }

    @Test
    fun `blank messages are ignored and text is trimmed`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()

            repo.send("   ")
            repo.send("  hi  ")

            assertEquals(listOf("hi" to SendState.Sent), repo.states())
        }

    @Test
    fun `a retryable failure keeps the message pending and preserves order`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            remote.results = mutableListOf(SendResult.Retryable)

            repo.send("first")

            assertEquals(listOf("first" to SendState.Pending), repo.states())
        }

    @Test
    fun `a rejected message is marked failed and can be retried`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            remote.results = mutableListOf(SendResult.Rejected)

            repo.send("bad")
            assertEquals(listOf("bad" to SendState.Failed), repo.states())

            repo.retry("m1")
            assertEquals(listOf("bad" to SendState.Sent), repo.states())
        }

    @Test
    fun `retry ignores messages that did not fail`() =
        runTest {
            val repo = repository(FakeNetwork(initial = true))
            runCurrent()
            repo.send("ok")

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

            val message = repo.messages().first().single()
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
                    .messages()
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
}
