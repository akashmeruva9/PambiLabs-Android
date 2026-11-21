package com.pambilabs.core.data.auth

import com.pambilabs.core.data.chat.StreamState
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.session.SessionStore
import com.pambilabs.core.data.session.StoredSession
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Phone sign-in against the backend. The backend keys a code on the phone number, so the challenge the screens
 * hold is only an opaque handle to the number, kept in memory: the number itself never goes into a route or a
 * saved state. After a process death the handle is gone and the user asks for a new code.
 */
internal class BackendAuthRepository(
    private val api: PambiApi,
    private val sessions: SessionStore,
    private val stream: StreamState,
    private val newChallengeId: () -> String = { UUID.randomUUID().toString() },
) : AuthRepository {
    private val phones = ConcurrentHashMap<String, PhoneNumber>()

    override suspend fun requestOtp(phone: PhoneNumber): AuthResult<OtpChallenge> =
        when (val r = api.requestOtp(phone.e164)) {
            is ApiResult.Ok -> {
                val id = newChallengeId()
                phones[id] = phone
                AuthResult.Success(challengeFor(id, phone))
            }

            else -> {
                AuthResult.Failure(r.toAuthError())
            }
        }

    override suspend fun resendOtp(challengeId: String): AuthResult<OtpChallenge> {
        val phone = phones[challengeId] ?: return AuthResult.Failure(AuthError.CodeExpired)
        return when (val r = api.requestOtp(phone.e164)) {
            is ApiResult.Ok -> AuthResult.Success(challengeFor(challengeId, phone))
            else -> AuthResult.Failure(r.toAuthError())
        }
    }

    override suspend fun verifyOtp(
        challengeId: String,
        code: String,
    ): AuthResult<Unit> {
        val phone = phones[challengeId] ?: return AuthResult.Failure(AuthError.CodeExpired)
        return when (val r = api.verifyOtp(phone.e164, code)) {
            is ApiResult.Ok -> {
                // A different person may be signing in on this phone: start their stream from the beginning.
                stream.clear()
                sessions.write(StoredSession(access = r.value.accessToken, refresh = r.value.refreshToken))
                phones.remove(challengeId)
                AuthResult.Success(Unit)
            }

            else -> {
                AuthResult.Failure(r.toAuthError())
            }
        }
    }

    private fun ApiResult<*>.toAuthError(): AuthError =
        when (this) {
            ApiResult.Offline -> AuthError.Network
            is ApiResult.Failure -> failureError()
            else -> AuthError.Unknown
        }

    private fun ApiResult.Failure.failureError(): AuthError =
        when (code) {
            "invalid_code" -> AuthError.InvalidCode
            "code_expired" -> AuthError.CodeExpired
            "too_many_attempts", "rate_limited" -> AuthError.TooManyAttempts
            else -> if (status == TOO_MANY_REQUESTS) AuthError.TooManyAttempts else AuthError.Unknown
        }

    private fun challengeFor(
        id: String,
        phone: PhoneNumber,
    ) = OtpChallenge(
        id = id,
        maskedPhone = "+91 ${phone.nationalNumber.take(2)}••• ••${phone.nationalNumber.takeLast(3)}",
        resendAfterSeconds = RESEND_SECONDS,
    )

    private companion object {
        const val RESEND_SECONDS = 30
        const val TOO_MANY_REQUESTS = 429
    }
}
