package com.pambilabs.core.data.account

import com.pambilabs.core.data.FakeApi
import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BackendDeviceRepositoryTest {
    private val api = FakeApi()
    private val sessions = MemorySessionStore(StoredSession("a", "r"))
    private val repo = BackendDeviceRepository(api, sessions)

    @Test
    fun `registering remembers the device id and the key it was for`() =
        runTest {
            assertEquals(AuthResult.Success(Unit), repo.registerDevice("key-1", true))

            assertEquals(StoredSession("a", "r", deviceId = "dev-1", devicePublicKey = "key-1"), sessions.current.value)
        }

    @Test
    fun `registering the same key again does nothing`() =
        runTest {
            repo.registerDevice("key-1", true)
            api.calls.clear()

            assertEquals(AuthResult.Success(Unit), repo.registerDevice("key-1", true))
            assertEquals(emptyList<String>(), api.calls)
        }

    @Test
    fun `a renewed key is registered and the old device is revoked`() =
        runTest {
            repo.registerDevice("key-1", true)
            api.registerDevice = ApiResult.Ok("dev-2")
            api.calls.clear()

            assertEquals(AuthResult.Success(Unit), repo.registerDevice("key-2", true))

            assertEquals(listOf("registerDevice:key-2", "revokeDevice:dev-1"), api.calls)
            assertEquals("dev-2", sessions.current.value?.deviceId)
        }

    @Test
    fun `a failed registration leaves nothing half-saved`() =
        runTest {
            api.registerDevice = ApiResult.Offline
            assertEquals(AuthResult.Failure(AuthError.Network), repo.registerDevice("key-1", true))
            api.registerDevice = ApiResult.Failure(400, "invalid_input")
            assertEquals(AuthResult.Failure(AuthError.Unknown), repo.registerDevice("key-1", true))

            assertEquals(StoredSession("a", "r"), sessions.current.value)
        }

    @Test
    fun `without a session there is nobody to register for`() =
        runTest {
            sessions.clear()

            assertEquals(AuthResult.Failure(AuthError.Unknown), repo.registerDevice("key-1", true))
            assertEquals(emptyList<String>(), api.calls)
        }
}
