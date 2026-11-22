package com.pambilabs.core.data.auth

import com.pambilabs.core.data.FakeApi
import com.pambilabs.core.data.MemorySessionStore
import com.pambilabs.core.data.MemoryStreamState
import com.pambilabs.core.data.chat.ChatTaskRef
import com.pambilabs.core.data.chat.StreamSnapshot
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.TokensDto
import com.pambilabs.core.data.session.StoredSession
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BackendAuthRepositoryTest {
    private val api = FakeApi()
    private val sessions = MemorySessionStore()
    private val stream = MemoryStreamState(StreamSnapshot("old", mapOf("default" to ChatTaskRef("task-0", "srv-0"))))
    private val phone = PhoneNumber.parse("98765 43210")!!
    private var ids = 0
    private val repo = BackendAuthRepository(api, sessions, stream) { "challenge-${ids++}" }

    private suspend fun challenge() = (repo.requestOtp(phone) as AuthResult.Success).value

    @Test
    fun `asking for a code gives a challenge that hides the number`() =
        runTest {
            val c = challenge()

            assertEquals("challenge-0", c.id)
            assertEquals("+91 98••• ••210", c.maskedPhone)
            assertEquals(listOf("requestOtp"), api.calls)
        }

    @Test
    fun `a right code signs in, keeps the tokens and restarts the stream`() =
        runTest {
            val c = challenge()

            assertEquals(AuthResult.Success(Unit), repo.verifyOtp(c.id, "123456"))

            assertEquals(StoredSession("access-1", "refresh-1"), sessions.current.value)
            assertEquals(StreamSnapshot(), stream.snapshot, "a new sign-in does not inherit the last user's position")
        }

    @Test
    fun `a challenge works once`() =
        runTest {
            val c = challenge()
            repo.verifyOtp(c.id, "123456")

            assertEquals(AuthResult.Failure(AuthError.CodeExpired), repo.verifyOtp(c.id, "123456"))
        }

    @Test
    fun `the backend's error codes become the screens' errors`() =
        runTest {
            val c = challenge()

            suspend fun verify(result: ApiResult<TokensDto>): AuthError {
                api.verifyOtp = result
                return (repo.verifyOtp(c.id, "000000") as AuthResult.Failure).error
            }

            assertEquals(AuthError.InvalidCode, verify(ApiResult.Failure(401, "invalid_code")))
            assertEquals(AuthError.CodeExpired, verify(ApiResult.Failure(401, "code_expired")))
            assertEquals(AuthError.TooManyAttempts, verify(ApiResult.Failure(401, "too_many_attempts")))
            assertEquals(AuthError.TooManyAttempts, verify(ApiResult.Failure(429, "rate_limited")))
            assertEquals(AuthError.Network, verify(ApiResult.Offline))
            assertEquals(AuthError.Unknown, verify(ApiResult.Failure(500, null)))
            assertNull(sessions.current.value, "a failed sign-in stores nothing")
        }

    @Test
    fun `too many code requests is reported as such`() =
        runTest {
            api.requestOtp = ApiResult.Failure(429, "rate_limited")

            assertEquals(AuthResult.Failure(AuthError.TooManyAttempts), repo.requestOtp(phone))
        }

    @Test
    fun `offline while asking for a code is a network error`() =
        runTest {
            api.requestOtp = ApiResult.Offline

            assertEquals(AuthResult.Failure(AuthError.Network), repo.requestOtp(phone))
        }

    @Test
    fun `resending asks again for the same number`() =
        runTest {
            val c = challenge()

            assertEquals(AuthResult.Success(c), repo.resendOtp(c.id))
            assertEquals(listOf("requestOtp", "requestOtp"), api.calls)
            assertEquals(AuthResult.Failure(AuthError.CodeExpired), repo.resendOtp("unknown"))
        }
}
