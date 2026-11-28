package com.pambilabs.core.data.connections

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.ConnectStartDto
import com.pambilabs.core.data.network.ConnectionChangesBody
import com.pambilabs.core.data.network.ConnectionDto
import com.pambilabs.core.data.network.ConnectionLoginDto
import com.pambilabs.core.data.network.ConnectionMailDto
import com.pambilabs.core.data.network.ConnectionsApi
import com.pambilabs.core.data.network.SavedFileDto
import com.pambilabs.core.data.network.SavedSecretDto
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class BackendConnectionsRepositoryTest {
    private val api = FakeConnectionsApi()
    private val reader = FakeReader()
    private val repo = BackendConnectionsRepository(api, reader)

    @Test
    fun `connections map to the app's types, unknown values included`() =
        runTest {
            api.connections =
                ApiResult.Ok(
                    listOf(
                        ConnectionDto(
                            site = "zepto.com",
                            name = "Zepto",
                            kinds = listOf("groceries", "teleport", "unheard_of"),
                            how = "web",
                            official = "coming_soon",
                            enabled = false,
                            login =
                                ConnectionLoginDto(
                                    session = true,
                                    expiresAt = "2026-12-24T10:00:00Z",
                                    password = true,
                                ),
                        ),
                        ConnectionDto(site = "", name = "Ownly", kinds = listOf("restaurant_food"), how = "app_only"),
                        ConnectionDto(site = "x.example", how = "carrier_pigeon", official = "someday"),
                    ),
                )

            val list = (repo.connections() as ConnectionsResult.Success).value

            assertEquals(
                Connection(
                    site = "zepto.com",
                    name = "Zepto",
                    kinds = listOf(ConnectionKind.Groceries, ConnectionKind.Other),
                    how = ConnectionHow.Web,
                    officialComingSoon = true,
                    enabled = false,
                    sessionSaved = true,
                    sessionExpiresAt = Instant.parse("2026-12-24T10:00:00Z"),
                    passwordSaved = true,
                ),
                list[0],
            )
            assertEquals(ConnectionHow.AppOnly, list[1].how)
            assertEquals(false, list[1].isWebSite)
            assertEquals(true, list[1].enabled)
            assertEquals(ConnectionHow.Unknown, list[2].how)
            assertEquals("x.example", list[2].name)
            assertEquals(false, list[2].officialComingSoon)
            assertEquals(false, list[2].hasLogin)
        }

    @Test
    fun `gmail maps to a mail connection with its reconnect date, and not connected has none`() =
        runTest {
            val login = ConnectionLoginDto(session = false, expiresAt = "2026-12-04T10:00:00Z", password = false)
            api.connections =
                ApiResult.Ok(
                    listOf(
                        ConnectionDto(
                            site = "gmail.com",
                            name = "Gmail",
                            kinds = listOf("mail"),
                            how = "api",
                            enabled = true,
                            login = login,
                            mail = ConnectionMailDto(connected = true, emailHint = "a•••@gmail.com", billWatch = true),
                        ),
                        ConnectionDto(
                            site = "gmail.com",
                            how = "api",
                            login = login,
                            mail = ConnectionMailDto(connected = false, emailHint = "", billWatch = null),
                        ),
                    ),
                )

            val (connected, off) = (repo.connections() as ConnectionsResult.Success).value

            assertEquals(ConnectionHow.Api, connected.how)
            assertEquals(listOf(ConnectionKind.Mail), connected.kinds)
            assertEquals(
                MailAccess(true, "a•••@gmail.com", true, Instant.parse("2026-12-04T10:00:00Z")),
                connected.mail,
            )
            assertTrue(connected.isMail)
            assertTrue(connected.isLinked)
            assertEquals(false, connected.isWebSite)
            assertNull(connected.sessionExpiresAt)
            assertEquals(MailAccess(false, null, false, null), off.mail)
            assertEquals(false, off.isLinked)
        }

    @Test
    fun `connecting returns the https sign-in page, and 409 and 404 say why it could not start`() =
        runTest {
            assertEquals(
                ConnectionsResult.Success("https://accounts.google.com/x"),
                repo.startConnect("gmail.com", "k1"),
            )
            assertEquals(listOf("startConnect:gmail.com|k1"), api.calls)

            api.startConnect = ApiResult.Ok(ConnectStartDto("javascript:alert(1)"))
            assertEquals(ConnectionsResult.Failure(ConnectionsError.Unknown), repo.startConnect("gmail.com", "k"))
            api.startConnect = ApiResult.Failure(409, null)
            assertEquals(
                ConnectionsResult.Failure(ConnectionsError.AlreadyConnected),
                repo.startConnect("gmail.com", "k"),
            )
            api.startConnect = ApiResult.Failure(404, null)
            assertEquals(ConnectionsResult.Failure(ConnectionsError.Unavailable), repo.startConnect("gmail.com", "k"))
            api.startConnect = ApiResult.Offline
            assertEquals(ConnectionsResult.Failure(ConnectionsError.Network), repo.startConnect("gmail.com", "k"))
        }

    @Test
    fun `bill watch changes only bill_watch`() =
        runTest {
            val r = repo.setBillWatch("gmail.com", false) as ConnectionsResult.Success

            assertEquals(false, r.value.mail?.billWatch)
            assertEquals(listOf("updateConnection:gmail.com|null|false"), api.calls)
        }

    @Test
    fun `an app link from the backend becomes a sign-in result`() {
        val segments = listOf("app", "connections", "gmail")
        assertEquals(LinkResult("gmail.com", LinkOutcome.Connected), ConnectionLinks.parse(segments, "1", null))
        assertEquals(LinkResult("gmail.com", LinkOutcome.Denied), ConnectionLinks.parse(segments, "0", "denied"))
        assertEquals(LinkResult("gmail.com", LinkOutcome.Expired), ConnectionLinks.parse(segments, "0", "expired"))
        assertEquals(LinkResult("gmail.com", LinkOutcome.Failed), ConnectionLinks.parse(segments, "0", "weird"))
        assertEquals(LinkResult("gmail.com", LinkOutcome.Failed), ConnectionLinks.parse(segments, null, null))
        assertNull(ConnectionLinks.parse(listOf("app", "connections", "outlook"), "1", null))
        assertNull(ConnectionLinks.parse(listOf("app", "connections"), "1", null))
    }

    @Test
    fun `a sign-in result is kept until shown, and a newer one is not lost`() {
        val links = ConnectionLinks()
        val first = LinkResult("gmail.com", LinkOutcome.Denied)
        val second = LinkResult("gmail.com", LinkOutcome.Connected)
        links.post(first)
        links.post(second)
        links.consume(first)
        assertEquals(second, links.result.value)
        links.consume(second)
        assertNull(links.result.value)
    }

    @Test
    fun `times with an offset or none are read, and nonsense is ignored`() {
        val t = Instant.parse("2026-11-26T10:00:00Z")
        assertEquals(t, BackendConnectionsRepository.parseTime("2026-11-26T15:30:00+05:30"))
        assertEquals(t, BackendConnectionsRepository.parseTime("2026-11-26T10:00:00"))
        assertNull(BackendConnectionsRepository.parseTime("soon"))
        assertNull(BackendConnectionsRepository.parseTime(null))
    }

    @Test
    fun `each documented status becomes its own error`() =
        runTest {
            val cases =
                mapOf(
                    400 to ConnectionsError.Invalid,
                    404 to ConnectionsError.NotFound,
                    409 to ConnectionsError.Full,
                    413 to ConnectionsError.TooLarge,
                    415 to ConnectionsError.UnsupportedType,
                    422 to ConnectionsError.NeverStored,
                    500 to ConnectionsError.Unknown,
                )
            for ((status, error) in cases) {
                api.addSecret = ApiResult.Failure(status, null)
                assertEquals(ConnectionsResult.Failure(error), repo.addSecret("k", "n", "", "p"))
            }
            api.addSecret = ApiResult.Offline
            assertEquals(ConnectionsResult.Failure(ConnectionsError.Network), repo.addSecret("k", "n", "", "p"))
            api.addSecret = ApiResult.SignedOut
            assertEquals(ConnectionsResult.Failure(ConnectionsError.SignedOut), repo.addSecret("k", "n", "", "p"))
        }

    @Test
    fun `a saved password's name and username are trimmed but the password is sent exactly`() =
        runTest {
            repo.addSecret("k1", "  SBI net banking ", " akash@gmail.com ", " pass word ")

            assertEquals(listOf("addSecret:k1|SBI net banking|akash@gmail.com| pass word "), api.calls)
        }

    @Test
    fun `saved passwords map their masked username, and older entries read as a name with no username`() =
        runTest {
            api.secrets =
                ApiResult.Ok(
                    listOf(
                        SavedSecretDto("s1", "SBI", "SBI", "ak•••@gmail.com", "", "2026-11-26T10:00:00Z"),
                        SavedSecretDto("s2", label = "FF number", hint = "IndiGo"),
                        SavedSecretDto("s3", name = "Blank", usernameMasked = " "),
                    ),
                )

            val got = (repo.secrets() as ConnectionsResult.Success).value

            assertEquals(
                SavedSecret("s1", "SBI", "ak•••@gmail.com", "", Instant.parse("2026-11-26T10:00:00Z")),
                got[0],
            )
            assertEquals(SavedSecret("s2", "FF number", null, "IndiGo", null), got[1])
            assertNull(got[2].usernameMasked)
        }

    @Test
    fun `a login's username is trimmed and its password is sent exactly`() =
        runTest {
            repo.saveLogin("irctc.co.in", " asha ", " pass ")

            assertEquals(listOf("saveLogin:irctc.co.in|asha| pass "), api.calls)
        }

    @Test
    fun `a picked file of another type is refused before anything is read`() =
        runTest {
            reader.described = PickedFile("content://x", "notes.docx", "application/msword", 100)

            assertEquals(ConnectionsResult.Failure(ConnectionsError.UnsupportedType), repo.describeFile("content://x"))
            assertEquals(0, reader.reads)
        }

    @Test
    fun `a picked file that is too large or empty is refused on the phone`() =
        runTest {
            reader.described = PickedFile("u", "big.pdf", "application/pdf", ConnectionLimits.MAX_FILE_BYTES + 1)
            assertEquals(ConnectionsResult.Failure(ConnectionsError.TooLarge), repo.describeFile("u"))

            reader.described = PickedFile("u", "empty.png", "image/png", 0)
            assertEquals(ConnectionsResult.Failure(ConnectionsError.EmptyFile), repo.describeFile("u"))

            reader.described = null
            assertEquals(ConnectionsResult.Failure(ConnectionsError.FileUnreadable), repo.describeFile("u"))
        }

    @Test
    fun `a file without a type from the phone is typed by its extension, and a long name is shortened`() =
        runTest {
            val long = "a".repeat(200) + ".JPG"
            reader.described = PickedFile("u", long, "", null)

            val picked = (repo.describeFile("u") as ConnectionsResult.Success).value

            assertEquals("image/jpeg", picked.mimeType)
            assertEquals(ConnectionLimits.MAX_FILE_NAME, picked.name.length)
            assertTrue(picked.name.endsWith(".JPG"))
        }

    @Test
    fun `uploading reads the file and sends its bytes with the trimmed label`() =
        runTest {
            reader.bytes = ReadResult.Bytes(byteArrayOf(1, 2, 3))
            api.uploadFile = ApiResult.Ok(SavedFileDto("f1", "Resume", "cv.pdf", "application/pdf", 3, null))

            val r = repo.uploadFile("k9", PickedFile("u", "cv.pdf", "application/pdf", 3), "  Resume ")

            assertEquals("f1", (r as ConnectionsResult.Success).value.id)
            assertEquals(listOf("uploadFile:k9|cv.pdf|Resume|application/pdf|3"), api.calls)
        }

    @Test
    fun `a file that grew too large or cannot be read is not uploaded`() =
        runTest {
            val file = PickedFile("u", "cv.pdf", "application/pdf", 3)
            reader.bytes = ReadResult.TooLarge
            assertEquals(ConnectionsResult.Failure(ConnectionsError.TooLarge), repo.uploadFile("k", file, "CV"))
            reader.bytes = ReadResult.Unreadable
            assertEquals(ConnectionsResult.Failure(ConnectionsError.FileUnreadable), repo.uploadFile("k", file, "CV"))
            reader.bytes = ReadResult.Bytes(ByteArray(0))
            assertEquals(ConnectionsResult.Failure(ConnectionsError.EmptyFile), repo.uploadFile("k", file, "CV"))
            assertEquals(emptyList<String>(), api.calls)
        }
}

private class FakeReader : PickedFileReader {
    var described: PickedFile? = null
    var bytes: ReadResult = ReadResult.Unreadable
    var reads = 0

    override suspend fun describe(uri: String): PickedFile? = described

    override suspend fun read(
        uri: String,
        maxBytes: Long,
    ): ReadResult {
        reads++
        return bytes
    }
}

private class FakeConnectionsApi : ConnectionsApi {
    val calls = mutableListOf<String>()
    var connections: ApiResult<List<ConnectionDto>> = ApiResult.Ok(emptyList())
    var addSecret: ApiResult<SavedSecretDto> = ApiResult.Ok(SavedSecretDto("s1"))
    var uploadFile: ApiResult<SavedFileDto> = ApiResult.Ok(SavedFileDto("f1"))
    var startConnect: ApiResult<ConnectStartDto> = ApiResult.Ok(ConnectStartDto("https://accounts.google.com/x"))

    override suspend fun startConnect(
        site: String,
        idempotencyKey: String,
    ): ApiResult<ConnectStartDto> {
        calls += "startConnect:$site|$idempotencyKey"
        return startConnect
    }

    override suspend fun updateConnection(
        site: String,
        changes: ConnectionChangesBody,
    ): ApiResult<ConnectionDto> {
        calls += "updateConnection:$site|${changes.enabled}|${changes.billWatch}"
        return ApiResult.Ok(
            ConnectionDto(site = site, how = "api", mail = ConnectionMailDto(true, null, changes.billWatch)),
        )
    }

    override suspend fun connections() = connections

    override suspend fun setConnectionEnabled(
        site: String,
        enabled: Boolean,
    ): ApiResult<ConnectionDto> = ApiResult.Ok(ConnectionDto(site = site, how = "web", enabled = enabled))

    override suspend fun forgetLogin(site: String): ApiResult<Unit> {
        calls += "forgetLogin:$site"
        return ApiResult.Ok(Unit)
    }

    override suspend fun saveLogin(
        site: String,
        username: String,
        password: String,
    ): ApiResult<Unit> {
        calls += "saveLogin:$site|$username|$password"
        return ApiResult.Ok(Unit)
    }

    var secrets: ApiResult<List<SavedSecretDto>> = ApiResult.Ok(emptyList())

    override suspend fun secrets(): ApiResult<List<SavedSecretDto>> = secrets

    override suspend fun addSecret(
        idempotencyKey: String,
        name: String,
        username: String,
        password: String,
    ): ApiResult<SavedSecretDto> {
        calls += "addSecret:$idempotencyKey|$name|$username|$password"
        return addSecret
    }

    override suspend fun deleteSecret(id: String): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun files(): ApiResult<List<SavedFileDto>> = ApiResult.Ok(emptyList())

    override suspend fun uploadFile(
        idempotencyKey: String,
        name: String,
        label: String,
        mimeType: String,
        bytes: ByteArray,
    ): ApiResult<SavedFileDto> {
        calls += "uploadFile:$idempotencyKey|$name|$label|$mimeType|${bytes.size}"
        return uploadFile
    }

    override suspend fun deleteFile(id: String): ApiResult<Unit> = ApiResult.Ok(Unit)
}
