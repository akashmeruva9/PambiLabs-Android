package com.pambilabs.core.data.network

import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class OkHttpRoutinesApiTest {
    private lateinit var server: MockWebServer
    private val sessions = MemorySessionStore(StoredSession("access-1", "refresh-1", deviceId = "dev-1"))

    @BeforeEach
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun stop() {
        server.shutdown()
    }

    private fun api(): RoutinesApi {
        val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        return OkHttpPambiApi(
            client = client,
            streamClient = client,
            baseUrl = server.url("/"),
            sessions = sessions,
            json = Json { ignoreUnknownKeys = true },
            onSignedOut = {},
        )
    }

    private fun json(
        body: String,
        status: Int = 200,
    ) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `the routines list parses the documented example, and unknown fields and kinds are tolerated`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"routines": [
                      {"id": "rtn-1", "title": "Weekly milk", "prompt": "Order 2 litres of Amul Taaza toned milk",
                       "schedule": {"kind": "weekly", "time": "08:00", "days": [1, 4], "day_of_month": null, "date": null},
                       "enabled": true, "chat_id": "c-1", "next_run_at": "2026-12-01T02:30:00Z",
                       "last_run_at": "2026-11-27T02:30:00Z", "last_status": "needs_you", "created_at": "x",
                       "colour": "orange"},
                      {"id": "rtn-2", "title": "Later", "prompt": "Something",
                       "schedule": {"kind": "every_full_moon", "phase": 3}, "enabled": false,
                       "chat_id": "c-2", "next_run_at": null, "last_run_at": null, "last_status": "teleported"}
                    ], "next": null}
                    """.trimIndent(),
                ),
            )

            val result = api().routines() as ApiResult.Ok

            val milk = result.value[0]
            assertEquals("rtn-1", milk.id)
            assertEquals(ScheduleDto("weekly", "08:00", listOf(1, 4), null, null), milk.schedule)
            assertEquals("c-1", milk.chatId)
            assertEquals("2026-12-01T02:30:00Z", milk.nextRunAt)
            assertEquals("needs_you", milk.lastStatus)
            assertEquals("every_full_moon", result.value[1].schedule?.kind)
            assertEquals("teleported", result.value[1].lastStatus)
            assertNull(result.value[1].nextRunAt)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/v1/me/routines", request.path)
            assertEquals("Bearer access-1", request.getHeader("Authorization"))
        }

    @Test
    fun `creating a routine posts it with an idempotency key and leaves unused schedule fields out`() =
        runBlocking {
            server.enqueue(json("""{"id":"rtn-9","title":"Recharge"}""", 201))

            val body =
                NewRoutineBody(
                    title = "Recharge",
                    prompt = "Recharge my Jio number with the 299 plan",
                    schedule = ScheduleDto(kind = "monthly", time = "09:30", dayOfMonth = 5),
                    enabled = true,
                )
            val result = api().createRoutine("k-1", body) as ApiResult.Ok

            assertEquals("rtn-9", result.value.id)
            val post = server.takeRequest()
            assertEquals("POST", post.method)
            assertEquals("/v1/me/routines", post.path)
            assertEquals("k-1", post.getHeader("Idempotency-Key"))
            assertEquals(
                """{"title":"Recharge","prompt":"Recharge my Jio number with the 299 plan",""" +
                    """"schedule":{"kind":"monthly","time":"09:30","day_of_month":5},"enabled":true}""",
                post.body.readUtf8(),
            )
        }

    @Test
    fun `a change sends only what changed, and pausing sends enabled false`() =
        runBlocking {
            server.enqueue(json("""{"id":"rtn-1","enabled":false}"""))

            api().updateRoutine("rtn-1", RoutineChangesBody(enabled = false))

            val put = server.takeRequest()
            assertEquals("PUT", put.method)
            assertEquals("/v1/me/routines/rtn-1", put.path)
            assertEquals("""{"enabled":false}""", put.body.readUtf8())
        }

    @Test
    fun `deleting uses the routine's own path, and an id cannot add segments`() =
        runBlocking {
            server.enqueue(json("""{"removed":true}"""))

            assertEquals(ApiResult.Ok(Unit), api().deleteRoutine("../x"))

            val request = server.takeRequest()
            assertEquals("DELETE", request.method)
            assertEquals("/v1/me/routines/..%2Fx", request.path)
        }

    @Test
    fun `running posts with an idempotency key and reads the chat`() =
        runBlocking {
            server.enqueue(json("""{"chat_id":"c-1","status":"running"}""", 202))

            val result = api().runRoutine("k-2", "rtn-1") as ApiResult.Ok

            assertEquals(RoutineRunDto("c-1", "running"), result.value)
            val post = server.takeRequest()
            assertEquals("POST", post.method)
            assertEquals("/v1/me/routines/rtn-1/run", post.path)
            assertEquals("k-2", post.getHeader("Idempotency-Key"))
        }

    @Test
    fun `a run skipped for today's limit is a 202 with its status`() =
        runBlocking {
            server.enqueue(json("""{"chat_id":"c-1","status":"skipped"}""", 202))

            assertEquals(ApiResult.Ok(RoutineRunDto("c-1", "skipped")), api().runRoutine("k-4", "rtn-1"))
        }

    @Test
    fun `a run refused while the last one is going keeps its 409`() =
        runBlocking {
            server.enqueue(json("""{"status":"busy"}""", 409))

            assertEquals(ApiResult.Failure(409, null), api().runRoutine("k-3", "rtn-1"))
        }

    @Test
    fun `suggestions parse with and without a schedule hint`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"suggestions": [
                      {"prompt": "Order milk", "times": 3, "last_at": "2026-11-25T02:00:00Z",
                       "schedule_hint": {"kind": "weekly", "time": "07:30", "days": [2]}},
                      {"prompt": "Check PNR", "times": 2, "last_at": null, "schedule_hint": null, "score": 0.4}
                    ]}
                    """.trimIndent(),
                ),
            )

            val result = api().routineSuggestions() as ApiResult.Ok

            assertEquals(3, result.value[0].times)
            assertEquals(listOf(2), result.value[0].scheduleHint?.days)
            assertNull(result.value[1].scheduleHint)
            assertEquals("/v1/me/routines/suggestions", server.takeRequest().path)
        }
}
