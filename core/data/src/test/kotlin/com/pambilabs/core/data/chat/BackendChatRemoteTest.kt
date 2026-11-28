package com.pambilabs.core.data.chat

import app.cash.turbine.test
import com.pambilabs.core.data.FakeApi
import com.pambilabs.core.data.FakeLocation
import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.MemoryStreamState
import com.pambilabs.core.data.health.EmergencyAlerts
import com.pambilabs.core.data.health.EmergencyReason
import com.pambilabs.core.data.health.HealthEvents
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.ApprovalDto
import com.pambilabs.core.data.network.QuoteDto
import com.pambilabs.core.data.network.SseEvent
import com.pambilabs.core.data.network.StepDto
import com.pambilabs.core.data.network.StreamException
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.secret.SecretKind
import com.pambilabs.core.data.secret.SecretRequest
import com.pambilabs.core.data.secret.SecretRequests
import com.pambilabs.core.data.session.StoredSession
import com.pambilabs.core.data.task.TaskPrompt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackendChatRemoteTest {
    private val api = FakeApi()
    private val sessions = MemorySessionStore(StoredSession("a", "r", deviceId = "dev-1"))
    private val state = MemoryStreamState()
    private val online = MutableStateFlow(true)
    private val retries = mutableListOf<Int>()
    private val locations = FakeLocation()

    private fun remote() =
        BackendChatRemote(
            api = api,
            sessions = sessions,
            state = state,
            signedIn = sessions.isSignedIn,
            online = online,
            clock = { 1_900_000_000_000L },
            json = Json { ignoreUnknownKeys = true },
            locations = locations,
            secrets = secrets,
            emergencies = emergencies,
            healthEvents = healthEvents,
            family = family,
            waitBeforeRetry = { retries += it },
        )

    private val emergencies = EmergencyAlerts()
    private val healthEvents = HealthEvents()
    private val family =
        com.pambilabs.core.data.family
            .FamilyEvents()

    private val secrets = SecretRequests()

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
            assertEquals(
                StreamSnapshot("1900000000001", mapOf("default" to ChatTaskRef("task-1", "srv-1900000000001"))),
                state.snapshot,
            )
        }

    @Test
    fun `a later reply for the same task updates that card instead of making a new one`() =
        runTest {
            state.snapshot =
                StreamSnapshot("1900000000001", mapOf("default" to ChatTaskRef("task-1", "srv-1900000000001")))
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
    fun `a helper's reply is their words with their name, never a task reply or a secret box`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("running"))
            api.streams +=
                streamOf(
                    SseEvent(
                        "1900000000003",
                        "message",
                        """{"text":"Yes Papa, pay it","from":{"kind":"helper","link_id":"fam-1","name":"Riya"},""" +
                            """"help_id":"fhp-1","secret":{"task_id":"task-1","kind":"otp"},"link":{"url":"https://x.example"}}""",
                    ),
                    SseEvent("1900000000004", "message", """{"text":"Who?","from":{"kind":"stranger"}}"""),
                )

            remote().events.test {
                val reply = awaitItem() as RemoteEvent.HelperReply
                assertEquals("Yes Papa, pay it", reply.text)
                assertEquals("Riya", reply.name)
                assertEquals("default", reply.chatId)
                cancelAndIgnoreRemainingEvents()
            }
            assertNull(secrets.request.value, "a helper can never open the secure box")
            assertTrue(api.latestTaskAsked.isEmpty(), "a helper's words are never tied to a task")
            assertEquals("1900000000004", state.snapshot.lastEventId)
        }

    @Test
    fun `a family event tells the family screens to refresh`() =
        runTest {
            api.streams +=
                streamOf(SseEvent("1900000000005", "family", """{"kind":"alert","link_id":"fam-1","id":"fal-1"}"""))
            family.changes.test {
                remote().events.test { cancelAndIgnoreRemainingEvents() }
                assertEquals(
                    com.pambilabs.core.data.family
                        .FamilyEvent("alert", "fam-1", "fal-1"),
                    awaitItem(),
                )
                cancelAndIgnoreRemainingEvents()
            }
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
    fun `a reply can carry a link button, and only web links are kept`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("succeeded"))
            api.streams +=
                streamOf(
                    SseEvent(
                        "1900000000001",
                        "message",
                        """{"text":"Your cart is ready.","link":{"url":"https://www.amazon.in/gp/cart/view.html","label":"Open Amazon","kind":"app","package":"in.amazon.mShop.android.shopping"}}""",
                    ),
                    SseEvent(
                        "1900000000002",
                        "message",
                        """{"text":"Odd link","link":{"url":"intent://evil#Intent;end","label":"Open","kind":"app","package":"x; rm -rf"}}""",
                    ),
                )

            remote().events.test {
                val first = awaitItem() as RemoteEvent.NewMessage
                assertEquals("https://www.amazon.in/gp/cart/view.html", first.linkUrl)
                assertEquals("Open Amazon", first.linkLabel)
                assertEquals("app", first.linkKind)
                assertEquals("in.amazon.mShop.android.shopping", first.linkPackage)
                val second = awaitItem() as RemoteEvent.NewMessage
                assertNull(second.linkUrl)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a code or login request opens the secure box, and unknown kinds are ignored`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("waiting_user"))
            api.streams +=
                streamOf(
                    SseEvent(
                        "1900000000001",
                        "message",
                        """{"text":"shop.example needs your login.","secret":{"task_id":"t9","kind":"login","host":"shop.example"}}""",
                    ),
                    SseEvent(
                        "1900000000002",
                        "message",
                        """{"text":"odd","secret":{"task_id":"t10","kind":"card","host":"x"}}""",
                    ),
                )
            remote().events.test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(
                SecretRequest("t9", SecretKind.Login, "shop.example", "shop.example needs your login."),
                secrets.request.value,
            )
        }

    @Test
    fun `a review request becomes an in-app Review button, never a web link`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("succeeded"))
            api.streams +=
                streamOf(
                    SseEvent(
                        "1900000000001",
                        "message",
                        """{"text":"Ready for you to check on Blinkit.","review":{"task_id":"t7","host":"blinkit.com"}}""",
                    ),
                )
            remote().events.test {
                val m = awaitItem() as RemoteEvent.NewMessage
                assertEquals(REVIEW_SCHEME + "t7", m.linkUrl)
                assertEquals("review", m.linkKind)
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
    fun `a spoken reply is fetched and handed over after its text`() =
        runTest {
            api.streams +=
                streamOf(
                    reply("1900000000001", "Done."),
                    SseEvent("1900000000002", "audio", """{"id":"spk-1","mime":"audio/wav"}"""),
                )

            remote().events.test {
                assertEquals("Done.", (awaitItem() as RemoteEvent.NewMessage).text)
                val spoken = awaitItem() as RemoteEvent.Spoken
                assertEquals(3, spoken.audio.size)
                assertEquals("audio/wav", spoken.mimeType)
                cancelAndIgnoreRemainingEvents()
            }
            assertTrue(api.calls.contains("spoken:spk-1"))
        }

    @Test
    fun `a spoken reply that cannot be fetched, or cannot be read, is skipped`() =
        runTest {
            api.spoken = ApiResult.Failure(404, "http_404")
            api.streams +=
                streamOf(
                    SseEvent("1900000000002", "audio", """{"id":"spk-gone"}"""),
                    SseEvent("1900000000003", "audio", "not json"),
                    reply("1900000000004", "Still here."),
                )

            remote().events.test {
                assertEquals("Still here.", (awaitItem() as RemoteEvent.NewMessage).text)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun taskIn(
        id: String,
        state: String,
        goal: String,
    ) = TaskDto(id = id, state = state, goal = goal)

    @Test
    fun `replies are filed under the chat the backend names, and each chat has its own task card`() =
        runTest {
            api.latestTasks["chat-a"] = ApiResult.Ok(taskIn("task-a", "running", "order food"))
            api.latestTasks["chat-b"] = ApiResult.Ok(taskIn("task-b", "running", "book a bus"))
            api.streams +=
                streamOf(
                    SseEvent("1900000000001", "message", """{"text":"Looking for biryani","chat":"chat-a"}"""),
                    SseEvent("1900000000002", "message", """{"text":"Checking buses","chat":"chat-b"}"""),
                )

            remote().events.test {
                val first = awaitItem() as RemoteEvent.NewMessage
                assertEquals("chat-a", first.chatId)
                assertEquals("order food", first.task?.title)
                awaitItem() // chat-a's task progress
                val second = awaitItem() as RemoteEvent.NewMessage
                assertEquals("chat-b", second.chatId)
                assertEquals("book a bus", second.task?.title)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(listOf("chat-a", "chat-b"), api.latestTaskAsked.filter { it.startsWith("chat-") }.take(2))
            // Each chat remembers which of its messages carries its own task's card.
            assertEquals(
                mapOf(
                    "chat-a" to ChatTaskRef("task-a", "srv-1900000000001"),
                    "chat-b" to ChatTaskRef("task-b", "srv-1900000000002"),
                ),
                state.snapshot.chats,
            )
        }

    @Test
    fun `a task left running in a chat is brought up to date when the app reconnects`() =
        runTest {
            state.snapshot =
                StreamSnapshot(
                    chats =
                        mapOf(
                            "chat-a" to ChatTaskRef("task-a", "srv-a"),
                            "chat-b" to ChatTaskRef("task-b", "srv-b"),
                        ),
                )
            api.latestTasks["chat-a"] = ApiResult.Ok(taskIn("task-a", "succeeded", "order food"))
            api.latestTasks["chat-b"] = ApiResult.Ok(taskIn("task-other", "running", "something newer"))
            api.streams += streamOf()

            remote().events.test {
                // chat-a finished while the app was away; chat-b's task is a different one, so it is left alone.
                val progress = awaitItem() as RemoteEvent.TaskProgress
                assertEquals("srv-a", progress.messageId)
                assertEquals(TaskStatus.Done, progress.status)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a message and a recording go to the chat they were written in`() =
        runTest {
            val remote = remote()
            remote.send("m1", "order food", "chat-a")
            assertEquals("chat-a", api.lastChat)
            remote.sendVoice("v1", ByteArray(2), "audio/mp4", "chat-b")
            assertEquals("chat-b", api.lastChat)
        }

    @Test
    fun `cancelling finds the chat from the card, and deleting a chat that is gone is fine`() =
        runTest {
            state.snapshot =
                StreamSnapshot(
                    chats =
                        mapOf(
                            "chat-a" to ChatTaskRef("task-a", "srv-a"),
                            "chat-b" to ChatTaskRef("task-b", "srv-b"),
                        ),
                )
            val remote = remote()

            assertEquals(SendResult.Delivered, remote.cancelTask("srv-b"))
            assertEquals(listOf("cancel:task-b"), api.calls)

            api.deleteChat = ApiResult.Failure(404, "http_404")
            assertEquals(SendResult.Delivered, remote.deleteChat("chat-a"))
            api.deleteChat = ApiResult.Failure(409, "http_409")
            assertEquals(SendResult.Rejected, remote.deleteChat("chat-a"))
            api.deleteChat = ApiResult.Offline
            assertEquals(SendResult.Retryable, remote.deleteChat("chat-a"))
            // The original conversation was never a chat on the backend.
            assertEquals(SendResult.Delivered, remote.deleteChat("default"))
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
    fun `a message and a recording carry where the phone is, when it can say`() =
        runTest {
            val remote = remote()
            remote.send("m1", "order food")
            assertEquals(locations.at, api.lastLocation)

            remote.sendVoice("v1", ByteArray(3), "audio/mp4")
            assertEquals(locations.at, api.lastLocation)

            // Location switched off: the message still goes, with no position.
            locations.permitted = false
            assertEquals(SendResult.Delivered, remote.send("m2", "order food"))
            assertNull(api.lastLocation)
        }

    @Test
    fun `a spoken message goes out with its type, and the answer is mapped like a typed one`() =
        runTest {
            val remote = remote()
            assertEquals(SendResult.Delivered, remote.sendVoice("v1", ByteArray(5), "audio/mp4"))
            assertEquals(listOf("voice:v1:5:audio/mp4"), api.calls)

            api.sendVoice = ApiResult.Offline
            assertEquals(SendResult.Retryable, remote.sendVoice("v2", ByteArray(5), "audio/mp4"))
            api.sendVoice = ApiResult.Failure(415, "http_415")
            assertEquals(SendResult.Rejected, remote.sendVoice("v3", ByteArray(5), "audio/mp4"))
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
            state.snapshot = StreamSnapshot(chats = mapOf("default" to ChatTaskRef("task-1", "srv-1")))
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
    fun `a running task is stopped by the backend's id before any reply has named it`() =
        runTest {
            val remote = remote()

            assertEquals(SendResult.Delivered, remote.stopTask("task-9"))
            assertEquals(listOf("cancel:task-9"), api.calls)
            api.cancel = ApiResult.Failure(409, "http_409")
            assertEquals(SendResult.Delivered, remote.stopTask("task-9"))
            api.cancel = ApiResult.Offline
            assertEquals(SendResult.Retryable, remote.stopTask("task-9"))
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

    @Test
    fun `a step event becomes a step, and one that cannot be placed or read is skipped`() =
        runTest {
            api.streams +=
                streamOf(
                    SseEvent("1900000000001", "step", """{"task_id":"t1","seq":1,"kind":"teleport","status":"done"}"""),
                    SseEvent("1900000000002", "step", """{"kind":"search","seq":2}"""),
                    SseEvent("1900000000003", "step", "not json"),
                    SseEvent(
                        "1900000000004",
                        "step",
                        """{"task_id":"t1","chat_id":"chat-a","seq":3,"kind":"option","status":"done",""" +
                            """"site":"blinkit.com","price":77,"eta_min":8.4,"at":"2026-11-18T12:00:41+00:00",""" +
                            """"brand_new":{"x":1}}""",
                    ),
                )

            remote().events.test {
                val unknown = (awaitItem() as RemoteEvent.Step).step
                assertEquals(StepKind.Unknown, unknown.kind)
                assertEquals("default", unknown.chatId)
                val option = (awaitItem() as RemoteEvent.Step).step
                assertEquals("chat-a", option.chatId)
                assertEquals("₹77", option.price)
                assertEquals(8, option.etaMinutes)
                assertEquals(1_795_003_241_000L, option.atMillis)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals("1900000000004", state.snapshot.lastEventId)
        }

    @Test
    fun `a reply names its task, from the backend or from the task it belongs to`() =
        runTest {
            api.latestTask = ApiResult.Ok(task("running"))
            api.streams += streamOf(reply("1900000000001", "On it"))
            remote().events.test {
                assertEquals("task-1", (awaitItem() as RemoteEvent.NewMessage).taskRef)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `steps are fetched to rebuild a task, and a failure gives null`() =
        runTest {
            api.steps =
                ApiResult.Ok(
                    listOf(
                        StepDto(taskId = "t1", seq = 1, kind = "plan", sites = listOf("blinkit.com", "zepto.com")),
                        StepDto(taskId = "t1", kind = "search"),
                    ),
                )
            val steps = remote().steps("t1")!!
            assertEquals(1, steps.size)
            assertEquals(listOf("blinkit.com", "zepto.com"), steps.single().sites)

            api.steps = ApiResult.Offline
            assertEquals(null, remote().steps("t1"))
        }

    @Test
    fun `a reply with an emergency field shows the app's own card, distress first, and the text still arrives`() =
        runTest {
            api.latestTask = ApiResult.Ok(null)
            api.streams +=
                streamOf(
                    SseEvent(
                        "1900000000001",
                        "message",
                        """{"text":"Call 112 now.","emergency":{"reason":"medical","numbers":[{"label_key":"x","number":"999"}],"new":1}}""",
                    ),
                )

            remote().events.test {
                assertEquals("Call 112 now.", (awaitItem() as RemoteEvent.NewMessage).text)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(EmergencyReason.Medical, emergencies.current.value)

            api.streams +=
                streamOf(SseEvent("1900000000002", "message", """{"text":"x","emergency":{"reason":"distress"}}"""))
            remote().events.test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(EmergencyReason.Distress, emergencies.current.value)
        }

    @Test
    fun `an emergency reason the app does not know still shows the medical card`() =
        runTest {
            api.latestTask = ApiResult.Ok(null)
            api.streams +=
                streamOf(SseEvent("1900000000001", "message", """{"text":"x","emergency":{"reason":"flood"}}"""))

            remote().events.test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(EmergencyReason.Medical, emergencies.current.value)
        }

    @Test
    fun `a prescription event tells the health screens and moves the stream on`() =
        runTest {
            healthEvents.prescriptionRead.test {
                api.streams +=
                    streamOf(SseEvent("1900000000005", "prescription", """{"id":"rx-1","status":"ready","x":1}"""))
                val following = backgroundScope.launch { remote().events.collect { } }
                assertEquals("rx-1", awaitItem())
                following.cancel()
            }
            assertEquals("1900000000005", state.snapshot.lastEventId)
        }
}
