package com.pambilabs.core.data.network

import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.screen.BackendScreenHelpRepository
import com.pambilabs.core.data.screen.CautionKind
import com.pambilabs.core.data.screen.NormBox
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.data.screen.ScamVerdict
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenError
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.core.data.screen.ScreenPicture
import com.pambilabs.core.data.screen.ScreenQuestion
import com.pambilabs.core.data.screen.ScreenResult
import com.pambilabs.core.data.screen.Sensitivity
import com.pambilabs.core.data.screen.SpokenQuestion
import com.pambilabs.core.data.screen.allowedUrl
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class OkHttpScreenApiTest {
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

    private fun api(): OkHttpPambiApi {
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

    private fun repo() = api().let { BackendScreenHelpRepository(it, it) }

    private fun json(
        body: String,
        status: Int = 200,
    ) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    private val picture = ScreenPicture(byteArrayOf(1, 2, 3), 0.5, ScreenGeometry(1080, 2400, 0))

    @Test
    fun `ask sends multipart with meta, image and audio, and parses the documented answer`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"session_id": "scr-1", "turn": 1, "heard": "isko kaise bharun", "language": "hi-IN",
                     "screen": {"kind": "bill_payment", "readable": true, "sensitive": "none", "new": 1},
                     "answer": {"text": "यह बिल है", "audio": {"id": "spk-1", "mime": "audio/mpeg"}},
                     "guide": {"steps": [
                        {"n": 1, "say": "नीला बटन दबाइए", "target": {"box": [0.08, 0.86, 0.92, 0.92], "label": "Pay Bill", "confidence": 0.84}, "final_action": true},
                        {"n": 2, "say": "", "target": null},
                        {"n": 3, "say": "फिर UPI चुनिए", "target": {"box": [0.9, 0.1, 0.1, 0.2], "label": "x", "confidence": 0.9}}
                     ], "more_steps": true},
                     "caution": {"kind": "final_step", "say": "यह आखिरी बटन है"},
                     "handoff": {"suggested_goal": " BESCOM बिल भरना "},
                     "scam": null, "extra": "ignored"}
                    """.trimIndent(),
                ),
            )
            val result =
                repo().ask(
                    "key-1",
                    ScreenQuestion(
                        action = ScreenAction.Ask,
                        picture = picture,
                        audio = SpokenQuestion(byteArrayOf(9, 9), "audio/mp4"),
                        language = "hi-IN",
                    ),
                ) as ScreenResult.Success

            val a = result.value
            assertEquals("scr-1", a.sessionId)
            assertEquals("bill_payment", a.screen.kind)
            assertEquals(Sensitivity.None, a.screen.sensitive)
            assertEquals("spk-1", a.audio?.id)
            assertEquals(2, a.steps.size, "a step with nothing to say is dropped")
            assertEquals(NormBox(0.08f, 0.86f, 0.92f, 0.92f), a.steps[0].target?.box)
            assertTrue(a.steps[0].finalAction)
            assertNull(a.steps[1].target, "an inverted box is not drawn")
            assertEquals(CautionKind.FinalStep, a.caution?.kind)
            assertEquals("BESCOM बिल भरना", a.suggestedGoal)

            val request = server.takeRequest()
            assertEquals("/v1/screen/ask", request.path)
            assertEquals("POST", request.method)
            assertEquals("key-1", request.getHeader("Idempotency-Key"))
            assertEquals("Bearer access-1", request.getHeader("Authorization"))
            assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
            val body = request.body.readUtf8()
            assertTrue(body.contains("name=\"meta\""))
            assertTrue(body.contains("\"action\":\"ask\""))
            assertTrue(body.contains("\"width_px\":1080"))
            assertTrue(body.contains("name=\"image\""))
            assertTrue(body.contains("Content-Type: image/jpeg"))
            assertTrue(body.contains("name=\"audio\""))
            assertTrue(body.contains("Content-Type: audio/mp4"))
        }

    @Test
    fun `unknown verdicts read as suspicious and only official call and report targets survive`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"session_id": "scr-2", "screen": {"sensitive": "fingerprint"}, "answer": {"text": "t"},
                     "scam": {"available": true, "verdict": "very_bad", "reasons": [{"code": "c", "text": "r"}],
                      "check_id": "scm-9",
                      "actions": [
                        {"id": "a", "kind": "call", "label": "Call 1930", "target": "tel:1930"},
                        {"id": "b", "kind": "call", "label": "Call them", "target": "tel:9999999999"},
                        {"id": "c", "kind": "open_url", "label": "Report", "target": "https://sancharsaathi.gov.in/sfc/"},
                        {"id": "d", "kind": "open_url", "label": "Evil", "target": "https://sancharsaathi.gov.in.evil.in/"},
                        {"id": "e", "kind": "teleport", "label": "New kind"}
                      ]}}
                    """.trimIndent(),
                ),
            )
            val a = (repo().ask("k", ScreenQuestion(ScreenAction.ScamCheck, picture)) as ScreenResult.Success).value
            assertEquals(
                Sensitivity.Other,
                a.screen.sensitive,
                "an unknown kind of sensitive input counts as sensitive",
            )
            val scam = a.scam!!
            assertEquals(ScamVerdict.Suspicious, scam.verdict)
            assertEquals("tel:1930", scam.actions[0].target)
            assertEquals(ScamActionKind.Advice, scam.actions[1].kind)
            assertNull(scam.actions[1].target)
            assertEquals("https://sancharsaathi.gov.in/sfc/", scam.actions[2].target)
            assertNull(scam.actions[3].target)
            assertEquals(ScamActionKind.Other, scam.actions[4].kind)
            assertEquals("scm-9", scam.checkId, "the check behind the verdict, for Report scam")
        }

    @Test
    fun `problem codes map to plain errors`() =
        runBlocking {
            val cases =
                listOf(
                    403 to "consent_required" to ScreenError.ConsentNeeded,
                    422 to "screen_not_heard" to ScreenError.NotHeard,
                    404 to "screen_session_not_found" to ScreenError.SessionGone,
                    413 to "screen_too_large" to ScreenError.TooLarge,
                    429 to "screen_rate_limited" to ScreenError.RateLimited,
                    503 to "screen_unavailable" to ScreenError.Unavailable,
                    504 to "screen_timeout" to ScreenError.Unavailable,
                    400 to "screen_bad_meta" to ScreenError.Unknown,
                )
            for ((pair, expected) in cases) {
                server.enqueue(json("""{"detail": "x", "code": "${pair.second}"}""", pair.first))
                val r = repo().ask("k", ScreenQuestion(ScreenAction.Explain, picture))
                assertEquals(ScreenResult.Failure(expected), r, "status ${pair.first}")
            }
        }

    @Test
    fun `ending a session and withdrawing consent call the documented routes`() =
        runBlocking {
            server.enqueue(MockResponse().setResponseCode(204))
            server.enqueue(json("""{"withdrawn": true}"""))
            server.enqueue(json("""{"recorded": true}""", 201))
            val r = repo()
            r.endSession("scr-9")
            assertEquals(ScreenResult.Success(Unit), r.withdrawConsent())
            assertEquals(ScreenResult.Success(Unit), r.grantConsent())
            val end = server.takeRequest()
            assertEquals("DELETE", end.method)
            assertEquals("/v1/screen/sessions/scr-9", end.path)
            val withdraw = server.takeRequest()
            assertEquals("/v1/me/consents/withdraw", withdraw.path)
            assertEquals("""{"consents":["screen_help"]}""", withdraw.body.readUtf8())
            val grant = server.takeRequest()
            assertEquals("/v1/me/consents", grant.path)
            assertTrue(grant.body.readUtf8().contains("\"screen_help\""))
        }

    @Test
    fun `report links must be the official sites over https`() {
        assertTrue(allowedUrl("https://cybercrime.gov.in"))
        assertTrue(allowedUrl("https://www.cybercrime.gov.in/report"))
        assertFalse(allowedUrl("http://cybercrime.gov.in"))
        assertFalse(allowedUrl("https://cybercrime.gov.in.example.com"))
        assertFalse(allowedUrl("https://user@cybercrime.gov.in"))
        assertFalse(allowedUrl("javascript:alert(1)"))
    }
}
