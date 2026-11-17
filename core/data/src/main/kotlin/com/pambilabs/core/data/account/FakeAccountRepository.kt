package com.pambilabs.core.data.account

import com.pambilabs.core.data.auth.AuthResult
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/** Stand-in until the backend profile and consent endpoints exist. Stores nothing. */
@Singleton
internal class FakeAccountRepository
    @Inject
    constructor() : AccountRepository {
        override suspend fun saveName(name: String): AuthResult<Unit> {
            delay(LATENCY_MS)
            return AuthResult.Success(Unit)
        }

        override suspend fun recordConsents(consents: Set<ConsentType>): AuthResult<Unit> {
            delay(LATENCY_MS)
            return AuthResult.Success(Unit)
        }

        private companion object {
            const val LATENCY_MS = 500L
        }
    }
