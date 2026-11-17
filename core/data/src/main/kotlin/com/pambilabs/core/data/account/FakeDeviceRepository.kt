package com.pambilabs.core.data.account

import com.pambilabs.core.data.auth.AuthResult
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/** Stand-in until the backend device-registration endpoint exists. Stores nothing. */
@Singleton
internal class FakeDeviceRepository
    @Inject
    constructor() : DeviceRepository {
        override suspend fun registerDevice(
            publicKeyBase64: String,
            isHardwareBacked: Boolean,
        ): AuthResult<Unit> {
            delay(LATENCY_MS)
            return AuthResult.Success(Unit)
        }

        private companion object {
            const val LATENCY_MS = 300L
        }
    }
