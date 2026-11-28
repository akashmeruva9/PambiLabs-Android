package com.pambilabs.core.data.network

import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class OkHttpConnectionsApiTest {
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

    private fun api(): ConnectionsApi {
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
    fun `the connections list parses the documented example, and unknown fields and values are tolerated`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"connections": [
                      {"site": "zepto.com", "name": "Zepto", "kinds": ["groceries"],
                       "how": "web", "official": "coming_soon", "enabled": true, "rank": 3,
                       "login": {"session": true, "expires_at": "2026-12-24T10:00:00Z", "password": false}},
                      {"site": "", "name": "Ownly", "kinds": ["restaurant_food"],
                       "how": "app_only", "official": null, "enabled": true,
                       "login": {"session": false, "expires_at": null, "password": false}},
                      {"site": "new.example", "name": "New", "kinds": ["teleport"], "how": "api", "official": "beta"}
                    ], "next": null}
                    """.trimIndent(),
                ),
            )

            val result = api().connections() as ApiResult.Ok

            val zepto = result.value[0]
            assertEquals("zepto.com", zepto.site)
            assertEquals(listOf("groceries"), zepto.kinds)
            assertEquals("coming_soon", zepto.official)
            assertEquals(true, zepto.login?.session)
            assertEquals("2026-12-24T10:00:00Z", zepto.login?.expiresAt)
            assertEquals("app_only", result.value[1].how)
            assertNull(result.value[1].official)
            assertEquals("api", result.value[2].how)
            assertNull(result.value[2].login)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/v1/me/connections", request.path)
            assertEquals("Bearer access-1", request.getHeader("Authorization"))
        }

    @Test
    fun `switching a site off sends enabled false and reads the connection back`() =
        runBlocking {
            server.enqueue(json("""{"site":"zepto.com","name":"Zepto","how":"web","enabled":false}"""))

            val result = api().setConnectionEnabled("zepto.com", false) as ApiResult.Ok

            assertEquals(false, result.value.enabled)
            val request = server.takeRequest()
            assertEquals("PUT", request.method)
            assertEquals("/v1/me/connections/zepto.com", request.path)
            assertEquals("""{"enabled":false}""", request.body.readUtf8())
        }

    @Test
    fun `a site name cannot add path segments of its own`() =
        runBlocking {
            server.enqueue(json("""{"removed":true}"""))

            api().forgetLogin("../secrets")

            val request = server.takeRequest()
            assertEquals("DELETE", request.method)
            assertEquals("/v1/me/connections/..%2Fsecrets/login", request.path)
        }

    @Test
    fun `forgetting a login and saving one use the documented paths`() =
        runBlocking {
            server.enqueue(json("""{"removed":true}"""))
            server.enqueue(json("""{"saved":true,"site":"irctc.co.in"}"""))

            assertEquals(ApiResult.Ok(Unit), api().forgetLogin("zepto.com"))
            assertEquals(ApiResult.Ok(Unit), api().saveLogin("irctc.co.in", "asha", "p@ss word"))

            val forget = server.takeRequest()
            assertEquals("DELETE", forget.method)
            assertEquals("/v1/me/connections/zepto.com/login", forget.path)
            val save = server.takeRequest()
            assertEquals("PUT", save.method)
            assertEquals("/v1/me/logins/irctc.co.in", save.path)
            assertEquals("""{"username":"asha","password":"p@ss word"}""", save.body.readUtf8())
        }

    @Test
    fun `a saved password is posted as name, username and password, and the list never has them`() =
        runBlocking {
            server.enqueue(
                json(
                    """{"id":"s1","name":"SBI net banking","username_masked":"ak•••@gmail.com","hint":"",""" +
                        """"created_at":"2026-11-26T10:00:00+00:00","label":"SBI net banking","new_field":1}""",
                    201,
                ),
            )
            server.enqueue(
                json(
                    """{"secrets":[{"id":"s1","name":"SBI net banking","username_masked":"ak•••@gmail.com",""" +
                        """"hint":"","created_at":null,"label":"SBI net banking"}]}""",
                ),
            )

            val added =
                api().addSecret("k1", "SBI net banking", "akash@gmail.com", "hunter2") as ApiResult.Ok
            val listed = api().secrets() as ApiResult.Ok

            assertEquals("s1", added.value.id)
            assertEquals("ak•••@gmail.com", added.value.usernameMasked)
            assertEquals(
                listOf(SavedSecretDto("s1", "SBI net banking", "SBI net banking", "ak•••@gmail.com", "", null)),
                listed.value,
            )
            val post = server.takeRequest()
            assertEquals("POST", post.method)
            assertEquals("/v1/me/secrets", post.path)
            assertEquals("k1", post.getHeader("Idempotency-Key"))
            assertEquals(
                """{"name":"SBI net banking","username":"akash@gmail.com","password":"hunter2"}""",
                post.body.readUtf8(),
            )
        }

    @Test
    fun `a password with no username leaves the username out, and an older backend's label is read`() =
        runBlocking {
            server.enqueue(json("""{"id":"s2","label":"FF number","hint":"IndiGo","created_at":null}""", 201))

            val added = api().addSecret("k2", "FF number", "", "6E123") as ApiResult.Ok

            assertEquals(SavedSecretDto("s2", null, "FF number", null, "IndiGo", null), added.value)
            assertEquals("""{"name":"FF number","password":"6E123"}""", server.takeRequest().body.readUtf8())
        }

    @Test
    fun `a refused detail keeps its status so the reason can be shown`() =
        runBlocking {
            server.enqueue(json("""{"detail":"That looks like a card number."}""", 422))

            val result = api().addSecret("k1", "Card", "", "4111111111111111")

            assertEquals(ApiResult.Failure(422, null), result)
        }

    @Test
    fun `a file is uploaded as the raw body with percent-encoded name and label headers`() =
        runBlocking {
            server.enqueue(
                json(
                    """{"id":"f1","label":"मेरा resume","name":"CV 2026.pdf","type":"application/pdf","size":4,"created_at":"2026-11-26T10:00:00Z"}""",
                    201,
                ),
            )
            val bytes = byteArrayOf(0x25, 0x50, 0x44, 0x46)

            val result = api().uploadFile("k2", "CV 2026.pdf", "मेरा resume", "application/pdf", bytes) as ApiResult.Ok

            assertEquals(4L, result.value.size)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/me/files", request.path)
            assertEquals("k2", request.getHeader("Idempotency-Key"))
            assertEquals("application/pdf", request.getHeader("Content-Type"))
            assertEquals("CV%202026.pdf", request.getHeader("X-Pambi-File-Name"))
            assertEquals("%E0%A4%AE%E0%A5%87%E0%A4%B0%E0%A4%BE%20resume", request.getHeader("X-Pambi-File-Label"))
            assertArrayEquals(bytes, request.body.readByteArray())
        }

    @Test
    fun `files are listed and removed by id`() =
        runBlocking {
            server.enqueue(
                json(
                    """{"files":[{"id":"f1","label":"Resume","name":"cv.pdf","type":"application/pdf","size":1024}]}""",
                ),
            )
            server.enqueue(json("""{"removed":true}"""))

            val listed = api().files() as ApiResult.Ok
            val removed = api().deleteFile("f1")

            assertEquals("cv.pdf", listed.value.single().name)
            assertEquals(ApiResult.Ok(Unit), removed)
            server.takeRequest()
            val delete = server.takeRequest()
            assertEquals("DELETE", delete.method)
            assertEquals("/v1/me/files/f1", delete.path)
        }

    @Test
    fun `percent-encoding writes a space as an escape, never a plus, and keeps a real plus`() {
        assertEquals("a%20b%2Bc", percentEncode("a b+c"))
    }

    // --- Gmail (an "api" connection) ---

    @Test
    fun `gmail parses with how api and its mail object, unknown fields tolerated`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"connections": [
                      {"site": "gmail.com", "name": "Gmail", "kinds": ["mail"], "how": "api", "official": null,
                       "enabled": true, "scopes": ["gmail.readonly"],
                       "login": {"session": false, "expires_at": "2026-12-04T10:00:00Z", "password": false},
                       "mail": {"connected": true, "email_hint": "a•••@gmail.com", "bill_watch": true,
                                "last_checked_at": "2026-11-27T03:00:00Z"}}
                    ]}
                    """.trimIndent(),
                ),
            )

            val gmail = (api().connections() as ApiResult.Ok).value.single()

            assertEquals("api", gmail.how)
            assertEquals(listOf("mail"), gmail.kinds)
            assertEquals("2026-12-04T10:00:00Z", gmail.login?.expiresAt)
            assertEquals(ConnectionMailDto(true, "a•••@gmail.com", true), gmail.mail)
        }

    @Test
    fun `connecting posts an empty body with an idempotency key and reads the auth url`() =
        runBlocking {
            server.enqueue(json("""{"auth_url":"https://accounts.google.com/o/oauth2/v2/auth?x=1","state":"s"}"""))

            val result = api().startConnect("gmail.com", "k-connect") as ApiResult.Ok

            assertEquals("https://accounts.google.com/o/oauth2/v2/auth?x=1", result.value.authUrl)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/me/connections/gmail.com/connect", request.path)
            assertEquals("k-connect", request.getHeader("Idempotency-Key"))
            assertEquals("{}", request.body.readUtf8())
        }

    @Test
    fun `connecting when already connected or switched off keeps the status`() =
        runBlocking {
            server.enqueue(json("""{"detail":"already connected"}""", 409))
            server.enqueue(json("""{"detail":"Not Found"}""", 404))

            assertEquals(ApiResult.Failure(409, null), api().startConnect("gmail.com", "k"))
            assertEquals(ApiResult.Failure(404, null), api().startConnect("gmail.com", "k"))
        }

    @Test
    fun `changing bill watch sends only that field`() =
        runBlocking {
            server.enqueue(
                json("""{"site":"gmail.com","how":"api","mail":{"connected":true,"bill_watch":false}}"""),
            )

            val result = api().updateConnection("gmail.com", ConnectionChangesBody(billWatch = false)) as ApiResult.Ok

            assertEquals(false, result.value.mail?.billWatch)
            val request = server.takeRequest()
            assertEquals("PUT", request.method)
            assertEquals("/v1/me/connections/gmail.com", request.path)
            assertEquals("""{"bill_watch":false}""", request.body.readUtf8())
        }

    // --- bills ---

    private fun billsApi(): BillsApi = api() as BillsApi

    @Test
    fun `bills parse with optional fields missing and unknown fields and values tolerated`() =
        runBlocking {
            server.enqueue(
                json(
                    """
                    {"bills": [
                      {"id": "b1", "biller": "BESCOM", "account_hint": "••1234",
                       "amount": {"paise": 124000, "display": "₹1,240"}, "due_date": "2026-12-05",
                       "period": "Nov 2026", "source": "gmail", "message_id": "m1", "status": "open",
                       "found_at": "2026-11-27T03:00:00Z", "confidence": 0.93},
                      {"id": "b2", "status": "snoozed", "source": "carrier_pigeon"}
                    ], "next": null}
                    """.trimIndent(),
                ),
            )

            val bills = (billsApi().bills("open") as ApiResult.Ok).value

            assertEquals("BESCOM", bills[0].biller)
            assertEquals(124000L, bills[0].amount?.paise)
            assertEquals("₹1,240", bills[0].amount?.display)
            assertEquals("2026-12-05", bills[0].dueDate)
            assertEquals("••1234", bills[0].accountHint)
            assertEquals("snoozed", bills[1].status)
            assertNull(bills[1].amount)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/v1/me/bills?status=open", request.path)
        }

    @Test
    fun `a bill's status is changed with an idempotency key`() =
        runBlocking {
            server.enqueue(json("""{"id":"b1","biller":"BESCOM","status":"paid"}"""))

            val result = billsApi().setBillStatus("k-paid", "b1", "paid") as ApiResult.Ok

            assertEquals("paid", result.value.status)
            val request = server.takeRequest()
            assertEquals("PUT", request.method)
            assertEquals("/v1/me/bills/b1", request.path)
            assertEquals("k-paid", request.getHeader("Idempotency-Key"))
            assertEquals("""{"status":"paid"}""", request.body.readUtf8())
        }
}
