package com.pambilabs.core.data.account

import com.pambilabs.core.data.auth.AuthResult

interface DeviceRepository {
    /**
     * Registers this device's signing public key (Base64 X.509) so the backend can verify approval signatures.
     * Idempotent: registering the same key again is a no-op.
     */
    suspend fun registerDevice(
        publicKeyBase64: String,
        isHardwareBacked: Boolean,
    ): AuthResult<Unit>
}
