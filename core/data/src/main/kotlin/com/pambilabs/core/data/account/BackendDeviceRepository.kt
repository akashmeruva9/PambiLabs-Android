package com.pambilabs.core.data.account

import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.session.SessionStore

/**
 * Registers the device's signing key with the backend and remembers the id it got back, which every approval
 * must name. Registering the key that is already registered does nothing; a new key (after the old one was
 * invalidated) is registered and the old device is revoked.
 */
internal class BackendDeviceRepository(
    private val api: PambiApi,
    private val sessions: SessionStore,
) : DeviceRepository {
    override suspend fun registerDevice(
        publicKeyBase64: String,
        isHardwareBacked: Boolean,
    ): AuthResult<Unit> {
        val current = sessions.read() ?: return AuthResult.Failure(AuthError.Unknown)
        if (current.deviceId != null && current.devicePublicKey == publicKeyBase64) {
            return AuthResult.Success(Unit)
        }
        return when (val r = api.registerDevice(publicKeyBase64)) {
            is ApiResult.Ok -> {
                sessions.update { it.copy(deviceId = r.value, devicePublicKey = publicKeyBase64) }
                // The old key can no longer sign; make sure the backend stops trusting it. Best effort.
                current.deviceId?.let { api.revokeDevice(it) }
                AuthResult.Success(Unit)
            }

            ApiResult.Offline -> {
                AuthResult.Failure(AuthError.Network)
            }

            else -> {
                AuthResult.Failure(AuthError.Unknown)
            }
        }
    }
}
