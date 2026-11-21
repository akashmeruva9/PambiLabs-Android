package com.pambilabs.core.data.chat

import app.cash.turbine.test
import com.pambilabs.core.data.FakeApi
import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.MemoryStreamState
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.ApprovalDto
import com.pambilabs.core.data.network.QuoteDto
import com.pambilabs.core.data.network.SseEvent
import com.pambilabs.core.data.network.StreamException
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.session.StoredSession
import com.pambilabs.core.data.task.TaskPrompt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackendChatRemoteTest {
    private val api = FakeApi()
    private val sessions = MemorySessionStore(StoredSession("a", "r", deviceId = "dev-1"))
    private val state = MemoryStreamState()
    private val online = MutableStateFlow(true)
    private val retries = mutableListOf<Int>()

    private fun remote() =
        BackendChatRemote(
            api = api,
            sessions = sessions,
            state = state,
            signedIn = sessions.isSignedIn,
            online = online,
            clock = { 1_900_000_000_000L },
            json = Json { ignoreUnknownKeys = true },
            waitBeforeRetry = { retries += it },
        )

    private fun reply(
        id: String,
        text: String,
    ) = SseEvent(id, "message", """{"text":"$text"}""")

    private fun task(
        state: String,
        approval: ApprovalDto? = null,
    ) = TaskDto(id = "task-1", state = state, goal = "order my usual", approval = approval)

    private fun approval() =
        ApprovalDto(
            id = "appr-1",
            hash = "h1",
            state = "pending",
            host = "shop.example",
            quote = QuoteDto(title = "Biryani", seller = "Imperio", total = "₹299", payment = "Cash on delivery"),
        )

    /** A stream that delivers [events] and then fails, so the loop under test stops asking. */
    private fun streamOf(vararg events: SseEvent) =
        flow {
            emit(SseEvent(null, SseEvent.OPEN, ""))
            events.forEach { emit(it) }
            throw StreamException(ApiResult.SignedOut)
        }

    @Test
    fun `the first reply of a live task carries the task card`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("running"))
            api.streams += streamOf(reply("1900000000001", "Searching for biryani…"))

            remote().events.test {
                val message = awaitItem() as RemoteEvent.NewMessage
                assertEquals("srv-1900000000001", message.id)
                assertEquals("Searching for biryani…", message.text)
                assertEquals(1_900_000_000_001L, message.atMillis)
                assertEquals(TaskCard("order my usual", TaskStatus.Working, null), message.task)
                val progress = awaitItem() as RemoteEvent.TaskProgress
                assertEquals("srv-1900000000001", progress.messageId)
                assertEquals(TaskStatus.Working, progress.status)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(StreamSnapshot("1900000000001", "task-1", "srv-1900000000001"), state.snapshot)
        }

    @Test
    fun `a later reply for the same task updates that card instead of making a new one`() =
        runTest {
            state.snapshot = StreamSnapshot("1900000000001", "task-1", "srv-1900000000001")
            api.latestTask = ApiResult.Ok(task("succeeded"))
            api.streams += streamOf(reply("1900000000009", "Your order is placed."))

            remote().events.test {
                // The catch-up on connecting refreshes the card first.
                assertEquals(TaskStatus.Done, (awaitItem() as RemoteEvent.TaskProgress).status)
                val message = awaitItem() as RemoteEvent.NewMessage
                assertNull(message.task)
                val progress = awaitItem() as RemoteEvent.TaskProgress
                assertEquals("srv-1900000000001", progress.messageId)
                assertEquals(TaskStatus.Done, progress.status)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(listOf("1900000000001"), api.streamStarts, "resumes after the last event it saw")
        }

    @Test
    fun `a task that is already over when it first replies gets no card`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("succeeded"))
            api.streams += streamOf(reply("1900000000001", "Hello!"))

            remote().events.test {
                val message = awaitItem() as RemoteEvent.NewMessage
                assertNull(message.task)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a quote becomes the approval prompt carrying the hash to sign`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("waiting_approval", approval()))
            api.streams += streamOf(reply("1900000000002", "Order 1 x Biryani for ₹299?"))

            remote().events.test {
                awaitItem() // the message
                val progress = awaitItem() as RemoteEvent.TaskProgress
                val request = (progress.prompt as TaskPrompt.Approval).request
                assertEquals(TaskStatus.NeedsYou, progress.status)
                assertEquals("h1", request.quoteHash)
                assertEquals(29_900L, request.totalMinor)
                assertEquals("srv-1900000000002", request.taskId)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `typing and acknowledgements are not messages`() =
        runTest {
            api.streams += streamOf(SseEvent("1", "ack", "{}"), SseEvent(null, "typing", "{}"))

            remote().events.test { expectNoEvents() }
        }

    @Test
    fun `nothing connects while signed out or offline, and it connects when both are fine`() =
        runTest {
            online.value = false
            api.streams += streamOf(reply("1900000000001", "Hi"))

            remote().events.test {
                expectNoEvents()
                assertEquals(0, api.streamStarts.size)
                online.value = true
                assertInstanceOf(RemoteEvent.NewMessage::class.java, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a dropped stream reconnects with growing waits, and a good connection resets them`() =
        runTest {
            val broken = flow<SseEvent> { throw StreamException(ApiResult.Offline) }
            api.streams += broken
            api.streams += broken
            api.streams +=
                flow {
                    emit(SseEvent(null, SseEvent.OPEN, ""))
                    emit(reply("1900000000001", "Back"))
                    throw StreamException(ApiResult.Offline)
                }
            api.streams += streamOf()

            remote().events.test {
                assertInstanceOf(RemoteEvent.NewMessage::class.java, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            // Two failed attempts, then a connection that opened (reset), then the final one.
            assertEquals(listOf(0, 1, 0), retries)
        }

    @Test
    fun `backoff grows to a cap`() {
        assertEquals(
            listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L),
            (0..6).map { BackendChatRemote.backoffMillis(it) },
        )
    }

    @Test
    fun `sending maps the answer so the outbox knows whether to try again`() =
        runTest {
            val remote = remote()

            suspend fun send(result: ApiResult<Unit>): SendResult {
                api.sendMessage = result
                return remote.send("m1", "hi")
            }

            assertEquals(SendResult.Delivered, send(ApiResult.Ok(Unit)))
            assertEquals(SendResult.Retryable, send(ApiResult.Offline))
            assertEquals(SendResult.Retryable, send(ApiResult.SignedOut))
            assertEquals(SendResult.Retryable, send(ApiResult.Failure(503, null)))
            assertEquals(SendResult.Retryable, send(ApiResult.Failure(429, "rate_limited")))
            assertEquals(SendResult.Retryable, send(ApiResult.Failure(401, "invalid_token")))
            assertEquals(SendResult.Rejected, send(ApiResult.Failure(400, "http_400")))
            assertEquals(listOf("send:m1"), api.calls.distinct(), "the message id is the idempotency key")
        }

    @Test
    fun `approving sends the device id and the signature`() =
        runTest {
            val result = remote().approve("srv-1", "appr-1", "c2ln")

            assertEquals(SendResult.Delivered, result)
            assertEquals(listOf("decide:appr-1:dev-1:c2ln"), api.calls)
        }

    @Test
    fun `approving without a registered device is refused without asking the server`() =
        runTest {
            sessions.write(StoredSession("a", "r"))

            assertEquals(SendResult.Rejected, remote().approve("srv-1", "appr-1", "c2ln"))
            assertEquals(emptyList<String>(), api.calls)
        }

    @Test
    fun `an approval the server no longer accepts is rejected, a network problem is retryable`() =
        runTest {
            val remote = remote()
            api.decide = ApiResult.Failure(409, "http_409")
            assertEquals(SendResult.Rejected, remote.approve("s", "a", "x"))
            api.decide = ApiResult.Failure(403, "http_403")
            assertEquals(SendResult.Rejected, remote.approve("s", "a", "x"))
            api.decide = ApiResult.Offline
            assertEquals(SendResult.Retryable, remote.approve("s", "a", "x"))
        }

    @Test
    fun `cancelling resolves the app's task id to the backend's`() =
        runTest {
            state.snapshot = StreamSnapshot(taskId = "task-1", ownerId = "srv-1")
            val remote = remote()

            assertEquals(SendResult.Delivered, remote.cancelTask("srv-1"))
            assertEquals(listOf("cancel:task-1"), api.calls)
            // A task that already ended is stopped as far as the user is concerned.
            api.cancel = ApiResult.Failure(409, "http_409")
            assertEquals(SendResult.Delivered, remote.cancelTask("srv-1"))
            // An older task the backend no longer tracks cannot be cancelled.
            assertEquals(SendResult.Rejected, remote.cancelTask("srv-0"))
        }

    @Test
    fun `there are no options to choose because the backend asks in words`() =
        runTest {
            assertEquals(SendResult.Rejected, remote().chooseOption("t", "o"))
        }

    @Test
    fun `a message the app cannot read is skipped`() =
        runTest {
            api.streams += streamOf(SseEvent("1900000000001", "message", "not json"), reply("1900000000002", "ok"))

            remote().events.test {
                assertEquals("srv-1900000000002", (awaitItem() as RemoteEvent.NewMessage).id)
                cancelAndIgnoreRemainingEvents()
            }
        }
}
