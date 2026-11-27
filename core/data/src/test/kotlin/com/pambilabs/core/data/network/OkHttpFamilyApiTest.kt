package com.pambilabs.core.data.network

import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.family.BackendFamilyRepository
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyQr
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class OkHttpFamilyApiTest {
    private lateinit var server: MockWebServer
    private val sessions = MemorySessionStore(StoredSession("access-1", "refresh-1", deviceId = "dev-1"))
    private var keys = 0

    @BeforeEach
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun stop() {
        server.shutdown()
    }

    private fun repository(): BackendFamilyRepository {
        val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        val api =
            OkHttpPambiApi(
                client = client,
                streamClient = client,
                baseUrl = server.url("/"),
                sessions = sessions,
                json = Json { ignoreUnknownKeys = true },
                onSignedOut = {},
            )
        return BackendFamilyRepository(api, sessions) { "key-${++keys}" }
    }

    private fun json(
        body: String,
        status: Int = 200,
    ) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body)

    private val link =
        """{"id": "fam-1", "role": "owner", "state": "active", "method": "qr", "other": {"name": "Riya"},
            "scopes": ["digest", "sos"]}"""

    @Test
    fun `redeeming a QR posts only the value, with an idempotency key`() =
        runBlocking {
            server.enqueue(
                json(
                    """{"link": $link, "consent": {"version": "fo-1", "scopes_default": ["digest", "suggest"],
                        "scopes_available": ["task_details", "digest", "suggest", "new.thing"], "always": ["sos"]}}""",
                    201,
                ),
            )
            val qr = FamilyQr.parse("pambi-family-v1:fin-1:abcdefghijklmnop1234")!!
            val result = repository().redeemQr(qr) as FamilyResult.Success
            assertEquals("fo-1", result.value.consent.version)
            assertEquals(listOf("digest", "suggest", "task_details", "new.thing"), result.value.consent.available)

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/family/invites/redeem", request.path)
            assertEquals("key-1", request.getHeader("Idempotency-Key"))
            assertEquals("Bearer access-1", request.getHeader("Authorization"))
            assertEquals("""{"qr":"pambi-family-v1:fin-1:abcdefghijklmnop1234"}""", request.body.readUtf8())
        }

    @Test
    fun `accepting sends the sorted scopes without sos, the device and the signature`() =
        runBlocking {
            server.enqueue(json(link))
            repository().accept("fam-1", setOf("suggest", "sos", "digest"), " Riya ", "fo-1", "c2ln")
            val request = server.takeRequest()
            assertEquals("/v1/family/links/fam-1/accept", request.path)
            assertNotNull(request.getHeader("Idempotency-Key"))
            assertEquals(
                """{"scopes":["digest","suggest"],"label":"Riya","consent_version":"fo-1","device_id":"dev-1","signature":"c2ln"}""",
                request.body.readUtf8(),
            )
        }

    @Test
    fun `too many wrong codes keeps the Retry-After, and a bare detail code is read`() =
        runBlocking {
            server.enqueue(
                json("""{"code": "too_many_attempts", "detail": "Try later"}""", 429).setHeader("Retry-After", "1800"),
            )
            server.enqueue(json("""{"detail": "not_allowed_for_suggestions"}""", 400))
            val repo = repository()
            assertEquals(
                FamilyResult.Failure(FamilyError.TooManyAttempts(1800)),
                repo.redeemCode("4821 3907"),
            )
            assertEquals("""{"code":"48213907"}""", server.takeRequest().body.readUtf8())
            assertEquals(
                FamilyResult.Failure(FamilyError.NotAllowedForSuggestions),
                repo.suggest("fam-1", "Send money", "Send 5000 to this UPI ID", null),
            )
        }

    @Test
    fun `a malformed code is refused on the phone and never sent`() =
        runBlocking {
            assertEquals(FamilyResult.Failure(FamilyError.InvalidInvite), repository().redeemCode("12 34"))
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `ending is quiet unless the owner chose to tell, and narrowing needs no signature`() =
        runBlocking {
            server.enqueue(json("""{"ended": true}"""))
            server.enqueue(json("""{"ended": true}"""))
            server.enqueue(json(link))
            val repo = repository()
            repo.end("fam-1")
            repo.end("fam-1", tellHelper = true)
            repo.narrowScopes("fam-1", setOf("digest", "sos"))
            val quiet = server.takeRequest()
            assertEquals("DELETE", quiet.method)
            assertEquals(0L, quiet.bodySize)
            assertEquals("""{"tell_helper":true}""", server.takeRequest().body.readUtf8())
            val put = server.takeRequest()
            assertEquals("PUT", put.method)
            assertEquals("""{"scopes":["digest"]}""", put.body.readUtf8())
        }

    @Test
    fun `asking for help and the helper's lists parse, with queries encoded`() =
        runBlocking {
            server.enqueue(json("""{"id": "fhp-1", "sent_to": 2}""", 201))
            server.enqueue(
                json(
                    """{"help": [{"id": "fhp-1", "link_id": "fam-1", "from": "Papa", "text": "Should I pay?",
                        "task_id": "t-1", "state": "open", "created_at": "2026-11-28T05:00:00Z",
                        "replies": [{"id": "r1", "text": "Yes, it's right", "mine": true}, {"id": "r2", "text": " "}]}]}""",
                ),
            )
            server.enqueue(
                json(
                    """{"alerts": [{"id": "fal-1", "link_id": "fam-1", "kind": "scam",
                "detail": {"scam_type": "sms"}, "seen_at": null}, {"id": "fal-2", "kind": "telepathy"}]}""",
                ),
            )
            val repo = repository()
            assertEquals(FamilyResult.Success(2), repo.askForHelp(text = " Should I pay? ", taskId = "t-1"))
            assertEquals("""{"text":"Should I pay?","task_id":"t-1"}""", server.takeRequest().body.readUtf8())

            val help = (repo.helpForMe() as FamilyResult.Success).value.single()
            assertEquals(1, help.replies.size, "an empty reply is dropped")
            assertEquals("/v1/family/help?state=open", server.takeRequest().path)

            val alerts = (repo.alerts("fam-1") as FamilyResult.Success).value
            assertEquals(1, alerts.size, "an alert kind the app cannot word is not shown")
            assertTrue(server.takeRequest().path!!.startsWith("/v1/family/alerts?link_id=fam-1&limit="))
        }

    @Test
    fun `simple mode is read from me and written to me ui`() =
        runBlocking {
            server.enqueue(json("""{"user_id": "u", "name": "Papa", "ui_mode": "simple", "text_scale": 1.4}"""))
            val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
            val api: FamilyApi =
                OkHttpPambiApi(client, client, server.url("/"), sessions, Json { ignoreUnknownKeys = true }) {}
            val me = (api.meUi() as ApiResult.Ok).value
            assertEquals("simple", me.uiMode)
            assertEquals(1.4, me.textScale)
            server.enqueue(json("""{"ui_mode": "standard", "text_scale": 1.0}"""))
            assertInstanceOf(ApiResult.Ok::class.java, api.setMeUi(MeUiBody(uiMode = "standard")))
            server.takeRequest()
            val put = server.takeRequest()
            assertEquals("/v1/me/ui", put.path)
            assertEquals("""{"ui_mode":"standard"}""", put.body.readUtf8())
        }
}
