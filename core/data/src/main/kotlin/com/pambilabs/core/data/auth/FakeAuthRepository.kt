package com.pambilabs.core.data.auth

import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stand-in until the backend auth endpoints exist (no OpenAPI contract yet).
 * Accepts the code [VALID_CODE]; replace with the generated-client implementation.
 */
@Singleton
internal class FakeAuthRepository
    @Inject
    constructor() : AuthRepository {
        private val phonesByChallenge = mutableMapOf<String, PhoneNumber>()
        private var counter = 0

        override suspend fun requestOtp(phone: PhoneNumber): AuthResult<OtpChallenge> {
            delay(LATENCY_MS)
            val id = "fake-challenge-${counter++}"
            phonesByChallenge[id] = phone
            return AuthResult.Success(challengeFor(id, phone))
        }

        override suspend fun resendOtp(challengeId: String): AuthResult<OtpChallenge> {
            delay(LATENCY_MS)
            val phone = phonesByChallenge[challengeId] ?: return AuthResult.Failure(AuthError.CodeExpired)
            return AuthResult.Success(challengeFor(challengeId, phone))
        }

        override suspend fun verifyOtp(
            challengeId: String,
            code: String,
        ): AuthResult<Unit> {
            delay(LATENCY_MS)
            if (challengeId !in phonesByChallenge) return AuthResult.Failure(AuthError.CodeExpired)
            return if (code == VALID_CODE) AuthResult.Success(Unit) else AuthResult.Failure(AuthError.InvalidCode)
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
            const val VALID_CODE = "123456"
            const val LATENCY_MS = 600L
            const val RESEND_SECONDS = 30
        }
    }
