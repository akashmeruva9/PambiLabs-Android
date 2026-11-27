package com.pambilabs.core.data.network

import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class OkHttpHealthApiTest {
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

    private fun api(): HealthApi {
        val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        return OkHttpPambiApi(
            client,
            client,
            server.url("/"),
            sessions,
            Json { ignoreUnknownKeys = true },
            onSignedOut = {},
        )
    }

    private fun json(
        body: String,
        status: Int = 200,
    ) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `the prescription object parses the documented example, with unknown fields and values tolerated`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"id": "rx-1", "file_id": "file-1", "status": "ready", "reason": null, "date": "2026-11-20",
                     "doctor_name_present": true, "patient_name_present": true, "used_for": "never shown",
                     "lines": [{"n": 1, "as_written": "Tab Pantocid 40 1-0-0 BF x 10d", "medicine": "Pantocid",
                                "strength": "40 mg", "form": "tablet", "dose": "1 tablet", "frequency": "1-0-0",
                                "timing": "before_food", "duration_days": 10, "confidence": "high", "unclear": [],
                                "reorder": "ok"},
                               {"n": 2, "medicine": null, "form": "lozenge", "timing": "at_bedtime",
                                "duration_days": "5", "confidence": "low", "unclear": ["medicine", "colour"],
                                "reorder": "maybe", "extra": {"a": 1}}],
                     "confirmed_at": null, "created_at": "2026-11-27T10:00:00Z"}
                    """.trimIndent(),
                ),
            )

            val rx = (api().prescription("rx-1") as ApiResult.Ok).value

            assertEquals("file-1", rx.fileId)
            assertEquals("Pantocid", rx.lines[0].medicine)
            assertEquals(JsonPrimitive(10), rx.lines[0].durationDays)
            assertEquals("lozenge", rx.lines[1].form)
            assertEquals("at_bedtime", rx.lines[1].timing)
            assertEquals(listOf("medicine", "colour"), rx.lines[1].unclear)
            assertNull(rx.confirmedAt)
            assertEquals("/v1/me/prescriptions/rx-1", server.takeRequest().path)
        }

    @Test
    fun `adding a prescription posts the file id with an idempotency key`() =
        runBlocking {
            server.enqueue(json("""{"id":"rx-9","status":"reading"}""", 202))

            val r = api().addPrescription("k-1", "file-1") as ApiResult.Ok

            assertEquals("rx-9", r.value.id)
            val post = server.takeRequest()
            assertEquals("POST", post.method)
            assertEquals("/v1/me/prescriptions", post.path)
            assertEquals("k-1", post.getHeader("Idempotency-Key"))
            assertEquals("""{"file_id":"file-1"}""", post.body.readUtf8())
        }

    @Test
    fun `saving lines leaves absent fields out and sends confirm`() =
        runBlocking {
            server.enqueue(json("""{"id":"rx-1","status":"ready","lines":[],"confirmed_at":"2026-11-27T10:00:00Z"}"""))

            api().savePrescription(
                "rx-1",
                PrescriptionLinesBody(listOf(LineBody(medicine = "Pantocid", durationDays = 10)), confirm = true),
            )

            val put = server.takeRequest()
            assertEquals("PUT", put.method)
            assertEquals(
                """{"lines":[{"medicine":"Pantocid","duration_days":10}],"confirm":true}""",
                put.body.readUtf8(),
            )
        }

    @Test
    fun `403 health_consent_needed and 409 prescription_not_confirmed keep their codes`() =
        runBlocking {
            server.enqueue(json("""{"code":"health_consent_needed","detail":"..."}""", 403))
            server.enqueue(json("""{"code":"prescription_not_confirmed","detail":"..."}""", 409))

            assertEquals(ApiResult.Failure(403, "health_consent_needed"), api().prescriptions())
            assertEquals(
                ApiResult.Failure(409, "prescription_not_confirmed"),
                api().prescriptionSpeech("rx-1", "hi-IN"),
            )
            server.takeRequest()
            assertEquals("/v1/me/prescriptions/rx-1/speech?lang=hi-IN", server.takeRequest().path)
        }

    @Test
    fun `speech audio is read as bytes with whatever type the server sends`() =
        runBlocking {
            server.enqueue(
                MockResponse().setHeader("Content-Type", "audio/mpeg").setBody(Buffer().write(byteArrayOf(1, 2, 3))),
            )

            val audio = (api().prescriptionSpeechAudio("rx-1", 2, "ta-IN") as ApiResult.Ok).value

            assertArrayEquals(byteArrayOf(1, 2, 3), audio.bytes)
            assertEquals("audio/mpeg", audio.mimeType)
            assertEquals("/v1/me/prescriptions/rx-1/speech/2/audio?lang=ta-IN", server.takeRequest().path)
        }

    @Test
    fun `consent is given with the health version and withdrawn with a delete`() =
        runBlocking {
            server.enqueue(json("{}", 201))
            server.enqueue(json("""{"withdrawn":true}"""))

            api().giveHealthConsent("health-2026-11-27")
            api().withdrawHealthConsent()

            assertEquals(
                """{"consents":["health_features"],"version":"health-2026-11-27"}""",
                server.takeRequest().body.readUtf8(),
            )
            val delete = server.takeRequest()
            assertEquals("DELETE", delete.method)
            assertEquals("/v1/me/consents/health_features", delete.path)
        }

    @Test
    fun `courses parse, and a new course and a pause send only what they must`() =
        runBlocking {
            server.enqueue(
                json(
                    """{"courses":[{"id":"med-1","prescription_id":"rx-1","line":1,"medicine":"Pantocid","times":["07:30"],
                        "start_date":"2026-11-27","end_date":null,"paused":false,"snooze":5}]}""",
                ),
            )
            server.enqueue(json("""{"id":"med-2","times":["08:00"]}""", 201))
            server.enqueue(json("""{"id":"med-1","times":["07:30"],"paused":true}"""))

            assertEquals(listOf("07:30"), (api().medicines() as ApiResult.Ok).value.single().times)
            api().addMedicine("k-2", NewMedicineBody("rx-1", 2, listOf("08:00"), "2026-11-27"))
            api().updateMedicine("med-1", MedicineChangesBody(paused = true))

            server.takeRequest()
            val post = server.takeRequest()
            assertEquals("k-2", post.getHeader("Idempotency-Key"))
            assertEquals(
                """{"prescription_id":"rx-1","line":2,"times":["08:00"],"start_date":"2026-11-27"}""",
                post.body.readUtf8(),
            )
            assertEquals("""{"paused":true}""", server.takeRequest().body.readUtf8())
        }

    @Test
    fun `health status parses, reader off included`() =
        runBlocking {
            server.enqueue(json("""{"consent":{"given":false,"version":null,"given_at":null},"reader":"off"}"""))

            val health = (api().health() as ApiResult.Ok).value

            assertEquals(false, health.consent?.given)
            assertEquals("off", health.reader)
        }
}
