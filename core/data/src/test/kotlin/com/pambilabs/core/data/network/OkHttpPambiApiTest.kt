package com.pambilabs.core.data.network

import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.location.DeviceLocation
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class OkHttpPambiApiTest {
    private lateinit var server: MockWebServer
    private val sessions = MemorySessionStore(StoredSession("access-1", "refresh-1", deviceId = "dev-1"))
    private var signedOutCalls = 0

    @BeforeEach
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun stop() {
        server.shutdown()
    }

    private fun api(): OkHttpPambiApi {
        val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        return OkHttpPambiApi(
            client = client,
            streamClient = client,
            baseUrl = server.url("/"),
            sessions = sessions,
            json = Json { ignoreUnknownKeys = true },
            onSignedOut = { signedOutCalls++ },
        )
    }

    private fun json(
        body: String,
        status: Int = 200,
    ) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    private fun problem(
        status: Int,
        code: String,
    ) = json("""{"type":"about:blank","title":"x","status":$status,"detail":"d","code":"$code"}""", status)

    private val tokens =
        """{"access_token":"access-2","refresh_token":"refresh-2","token_type":"Bearer","expires_in":900}"""

    @Test
    fun `a signed-in call carries the token and the idempotency key`() =
        runBlocking {
            server.enqueue(json("""{"message_id":"app:m1"}""", 202))

            val result = api().sendMessage("m1", "order my usual", null)

            assertEquals(ApiResult.Ok(Unit), result)
            val request = server.takeRequest()
            assertEquals("/v1/messages", request.path)
            assertEquals("Bearer access-1", request.getHeader("Authorization"))
            assertEquals("m1", request.getHeader("Idempotency-Key"))
            assertEquals("""{"text":"order my usual"}""", request.body.readUtf8())
        }

    @Test
    fun `an expired token is refreshed once, saved, and the call repeated with the new one`() =
        runBlocking {
            server.enqueue(problem(401, "invalid_token"))
            server.enqueue(json(tokens))
            server.enqueue(json("{}", 202))

            val result = api().sendMessage("m1", "hi", null)

            assertEquals(ApiResult.Ok(Unit), result)
            assertEquals("Bearer access-1", server.takeRequest().getHeader("Authorization"))
            val refresh = server.takeRequest()
            assertEquals("/v1/auth/refresh", refresh.path)
            assertEquals("""{"refresh_token":"refresh-1"}""", refresh.body.readUtf8())
            assertNull(refresh.getHeader("Authorization"))
            assertEquals("Bearer access-2", server.takeRequest().getHeader("Authorization"))
            // The new pair is stored, and the device id is kept.
            assertEquals(StoredSession("access-2", "refresh-2", deviceId = "dev-1"), sessions.current.value)
        }

    @Test
    fun `calls that expire together refresh once, because a refresh token works only once`() =
        runBlocking {
            val refreshes = AtomicInteger()
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse =
                        when {
                            request.path == "/v1/auth/refresh" -> {
                                refreshes.incrementAndGet()
                                Thread.sleep(150)
                                json(tokens)
                            }

                            request.getHeader("Authorization") == "Bearer access-2" -> {
                                json("{}", 202)
                            }

                            else -> {
                                problem(401, "invalid_token")
                            }
                        }
                }

            val api = api()
            val results = (1..4).map { async { api.sendMessage("m$it", "hi", null) } }.awaitAll()

            assertTrue(results.all { it == ApiResult.Ok(Unit) }, results.toString())
            assertEquals(1, refreshes.get())
        }

    @Test
    fun `a refused refresh ends the session`() =
        runBlocking {
            server.enqueue(problem(401, "invalid_token"))
            server.enqueue(problem(401, "session_ended"))

            val result = api().sendMessage("m1", "hi", null)

            assertEquals(ApiResult.SignedOut, result)
            assertNull(sessions.current.value)
            assertEquals(1, signedOutCalls)
        }

    @Test
    fun `a refresh that fails for any other reason keeps the session and the call is retryable`() =
        runBlocking {
            server.enqueue(problem(401, "invalid_token"))
            server.enqueue(MockResponse().setResponseCode(503))

            val result = api().sendMessage("m1", "hi", null)

            assertEquals(ApiResult.Offline, result)
            assertEquals("refresh-1", sessions.current.value?.refresh)
            assertEquals(0, signedOutCalls)
        }

    @Test
    fun `no session means signed out without touching the network`() =
        runBlocking {
            sessions.clear()

            assertEquals(ApiResult.SignedOut, api().sendMessage("m1", "hi", null))
            assertEquals(0, server.requestCount)
            // The app is told, so it sends the user to sign in instead of waiting for a connection.
            assertEquals(1, signedOutCalls)
        }

    @Test
    fun `an error carries the server's stable code`() =
        runBlocking {
            server.enqueue(problem(401, "code_expired"))

            val result = api().verifyOtp("+919876543210", "123456")

            assertEquals(ApiResult.Failure(401, "code_expired"), result)
            // A sign-in call never tries to refresh.
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `an error with no problem body still reports the status`() =
        runBlocking {
            server.enqueue(MockResponse().setResponseCode(502).setBody("<html>bad gateway</html>"))

            assertEquals(ApiResult.Failure(502, null), api().requestOtp("+919876543210"))
        }

    @Test
    fun `verifying a code returns the tokens`() =
        runBlocking {
            server.enqueue(json(tokens))

            val result = api().verifyOtp("+919876543210", "123456") as ApiResult.Ok

            assertEquals(TokensDto("access-2", "refresh-2"), result.value)
            assertEquals("""{"phone":"+919876543210","code":"123456"}""", server.takeRequest().body.readUtf8())
        }

    @Test
    fun `no answer from the server is offline`() =
        runBlocking {
            server.shutdown()

            assertEquals(ApiResult.Offline, api().sendMessage("m1", "hi", null))
        }

    @Test
    fun `no task yet is not an error`() =
        runBlocking {
            server.enqueue(problem(404, "http_404"))

            assertEquals(ApiResult.Ok(null), api().latestTask())
        }

    @Test
    fun `a task is read with unknown fields ignored`() =
        runBlocking {
            server.enqueue(
                json(
                    """{"id":"task-1","state":"waiting_approval","goal":"g","new_thing":1,
                    |"approval":{"id":"a","hash":"h","state":"pending","host":"x",
                    |"quote":{"title":"t","total":"₹299","extra":true}}}
                    """.trimMargin(),
                ),
            )

            val task = (api().latestTask() as ApiResult.Ok).value

            assertEquals("h", task?.approval?.hash)
            assertEquals("₹299", task?.approval?.quote?.total)
        }

    @Test
    fun `an approval names the device and carries the signature`() =
        runBlocking {
            server.enqueue(json("""{"approval_id":"appr-1"}""", 202))

            assertEquals(ApiResult.Ok(Unit), api().decide("appr-1", "dev-1", "c2ln"))

            val request = server.takeRequest()
            assertEquals("/v1/approvals/appr-1/decide", request.path)
            assertEquals(
                """{"decision":"approve","device_id":"dev-1","signature":"c2ln"}""",
                request.body.readUtf8(),
            )
        }

    @Test
    fun `the name and the consents are sent as the backend expects`() =
        runBlocking {
            server.enqueue(json("""{"saved":true}"""))
            server.enqueue(json("""{"recorded":true}""", 201))

            assertEquals(ApiResult.Ok(Unit), api().saveName("Asha"))
            assertEquals(ApiResult.Ok(Unit), api().recordConsents(listOf("terms_and_privacy"), "2026-11"))

            val name = server.takeRequest()
            assertEquals("PUT", name.method)
            assertEquals("/v1/me/name", name.path)
            assertEquals("""{"name":"Asha"}""", name.body.readUtf8())
            val consent = server.takeRequest()
            assertEquals("/v1/me/consents", consent.path)
            assertEquals("""{"consents":["terms_and_privacy"],"version":"2026-11"}""", consent.body.readUtf8())
        }

    @Test
    fun `a recording is sent as the body with its audio type and the idempotency key`() =
        runBlocking {
            server.enqueue(json("""{"message_id":"app:v1"}""", 202))

            assertEquals(ApiResult.Ok(Unit), api().sendVoice("v1", byteArrayOf(1, 2, 3), "audio/mp4", null))

            val request = server.takeRequest()
            assertEquals("/v1/voice", request.path)
            assertEquals("audio/mp4", request.getHeader("Content-Type"))
            assertEquals("v1", request.getHeader("Idempotency-Key"))
            assertEquals("Bearer access-1", request.getHeader("Authorization"))
            assertEquals(listOf<Byte>(1, 2, 3), request.body.readByteArray().toList())
        }

    @Test
    fun `the phone's position goes with a message in a header, with a dot whatever the language`() =
        runBlocking {
            server.enqueue(json("{}", 202))
            java.util.Locale.setDefault(java.util.Locale.GERMANY)

            api().sendMessage("m1", "order food", DeviceLocation(12.97161, 77.64123, 24.6f))
            java.util.Locale.setDefault(java.util.Locale.ENGLISH)

            assertEquals("12.97161,77.64123,25", server.takeRequest().getHeader("X-Pambi-Location"))
        }

    @Test
    fun `no position means no header`() =
        runBlocking {
            server.enqueue(json("{}", 202))

            api().sendMessage("m1", "hi", null)

            assertNull(server.takeRequest().getHeader("X-Pambi-Location"))
        }

    @Test
    fun `an address with a position carries it, and the saved list is read`() =
        runBlocking {
            server.enqueue(json("""{"id":"p1"}""", 201))
            server.enqueue(
                json(
                    """{"places":[{"id":"p1","label":"Home","line":"12 MG Road","city":"Pune","pincode":"411001",
                    |"lat":18.52,"lon":73.85},{"id":"p2","label":"Work","line":"x","city":"y","pincode":"560001"}]}
                    """.trimMargin(),
                ),
            )
            server.enqueue(json("""{"deleted":true}"""))
            server.enqueue(json("""{"user_id":"u","name":"Asha"}"""))

            api().savePlace("Home", "12 MG Road", "Pune", "411001", DeviceLocation(18.52, 73.85, 10f))
            assertEquals(
                """{"label":"Home","line":"12 MG Road","city":"Pune","pincode":"411001","lat":18.52,"lon":73.85}""",
                server.takeRequest().body.readUtf8(),
            )

            val places = (api().places() as ApiResult.Ok).value
            assertEquals(listOf("Home", "Work"), places.map { it.label })
            assertEquals(18.52, places[0].lat)
            assertNull(places[1].lat)
            assertEquals("GET", server.takeRequest().method)

            assertEquals(ApiResult.Ok(Unit), api().deletePlace("p1"))
            val delete = server.takeRequest()
            assertEquals("DELETE", delete.method)
            assertEquals("/v1/me/places/p1", delete.path)

            assertEquals(ApiResult.Ok("Asha"), api().profileName())
        }

    @Test
    fun `an address is sent as the backend expects`() =
        runBlocking {
            server.enqueue(json("""{"id":"place-1"}""", 201))

            assertEquals(ApiResult.Ok(Unit), api().savePlace("Home", "12 MG Road", "Bengaluru", "560038", null))

            val request = server.takeRequest()
            assertEquals("/v1/me/places", request.path)
            assertEquals(
                """{"label":"Home","line":"12 MG Road","city":"Bengaluru","pincode":"560038"}""",
                request.body.readUtf8(),
            )
        }

    @Test
    fun `a spoken reply is fetched as bytes with its audio type`() =
        runBlocking {
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "audio/mpeg; charset=binary")
                    .setBody(okio.Buffer().write(byteArrayOf(7, 8, 9))),
            )

            val audio = (api().spokenReply("spk-1") as ApiResult.Ok).value

            assertEquals(listOf<Byte>(7, 8, 9), audio.bytes.toList())
            assertEquals("audio/mpeg", audio.mimeType)
            assertEquals("/v1/audio/spk-1", server.takeRequest().path)
        }

    @Test
    fun `a spoken reply that is gone is a failure, not a crash`() =
        runBlocking {
            server.enqueue(problem(404, "http_404"))

            assertEquals(ApiResult.Failure(404, "http_404"), api().spokenReply("spk-old"))
        }

    @Test
    fun `a chat is named in a header, and the original conversation has none`() =
        runBlocking {
            server.enqueue(json("{}", 202))
            server.enqueue(json("{}", 202))
            server.enqueue(problem(404, "http_404"))
            server.enqueue(problem(404, "http_404"))
            server.enqueue(json("""{"deleted":true}"""))

            api().sendMessage("m1", "hi", null, "chat-a")
            api().sendMessage("m2", "hi", null)
            api().latestTask("chat-a")
            api().latestTask()
            assertEquals(ApiResult.Ok(Unit), api().deleteChat("chat-a"))

            assertEquals("chat-a", server.takeRequest().getHeader("X-Pambi-Chat"))
            assertNull(server.takeRequest().getHeader("X-Pambi-Chat"))
            assertEquals("chat-a", server.takeRequest().getHeader("X-Pambi-Chat"))
            assertNull(server.takeRequest().getHeader("X-Pambi-Chat"))
            val delete = server.takeRequest()
            assertEquals("DELETE", delete.method)
            assertEquals("/v1/chats/chat-a", delete.path)
        }

    @Test
    fun `registering a device returns its id`() =
        runBlocking {
            server.enqueue(json("""{"device_id":"dev-9"}""", 201))

            assertEquals(ApiResult.Ok("dev-9"), api().registerDevice("a2V5"))

            assertEquals("""{"platform":"android","public_key":"a2V5"}""", server.takeRequest().body.readUtf8())
        }

    @Test
    fun `the stream resumes after the last event and delivers parsed events`() =
        runBlocking {
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(": connected\n\nid: 1794942569155\nevent: message\ndata: {\"text\":\"Hello!\"}\n\n"),
            )

            val events = api().stream("1794942569100").toList()

            assertEquals(
                listOf(
                    SseEvent(null, SseEvent.OPEN, ""),
                    SseEvent("1794942569155", "message", """{"text":"Hello!"}"""),
                ),
                events,
            )
            val request = server.takeRequest()
            assertEquals("1794942569100", request.getHeader("Last-Event-ID"))
            assertEquals("text/event-stream", request.getHeader("Accept"))
        }

    @Test
    fun `a stream that cannot be opened says why`() =
        runBlocking {
            server.enqueue(problem(500, "http_500"))

            val failure = runCatching { api().stream(null).toList() }.exceptionOrNull()

            assertInstanceOf(StreamException::class.java, failure)
            assertEquals(ApiResult.Failure(500, "http_500"), (failure as StreamException).result)
        }

    @Test
    fun `a take-over pass is read with its instruction and prefill`() =
        runBlocking {
            server.enqueue(
                json(
                    """{"url":"https://www.bills.example/pay","host":"www.bills.example","cookies":[],""" +
                        """"local_storage":{},"kind":"takeover","instruction":"Solve the sum, then tap Done.",""" +
                        """"prefill":[{"selector":"#ltscno","value":"30621645"}],"later":1}""",
                ),
            )

            val got = api().takeoverSession("task-9") as ApiResult.Ok

            assertEquals("Solve the sum, then tap Done.", got.value.instruction)
            assertEquals(listOf(PrefillDto("#ltscno", "30621645")), got.value.prefill)
            assertEquals("/v1/tasks/task-9/takeover-session", server.takeRequest().path)
        }

    @Test
    fun `a hand-back carries its idempotency key and the page's session`() =
        runBlocking {
            server.enqueue(json("""{"accepted":true,"opened":true}""", 202))

            val body =
                TakeoverResultBody(
                    "https://www.bills.example/bill",
                    listOf(HandBackCookieDto("JSESSIONID", "s1")),
                    mapOf("https://www.bills.example" to mapOf("k" to "v")),
                )
            assertTrue(api().takeoverResult("task-9", body, "key-1") is ApiResult.Ok)
            assertTrue("s1" !in body.toString(), "the session never shows up in a log line")

            val sent = server.takeRequest()
            assertEquals("/v1/tasks/task-9/takeover-result", sent.path)
            assertEquals("key-1", sent.getHeader("Idempotency-Key"))
            val text = sent.body.readUtf8()
            assertTrue("\"name\":\"JSESSIONID\"" in text && "\"local_storage\"" in text, text)
        }
}
