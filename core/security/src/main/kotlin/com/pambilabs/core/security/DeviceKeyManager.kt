package com.pambilabs.core.security

import java.security.Signature

/** Public facts about the device key. Safe to send to the backend. */
data class DeviceKeyInfo(
    /** X.509 SubjectPublicKeyInfo, Base64 (no wrap). The backend verifies approval signatures with it. */
    val publicKeyBase64: String,
    /** True when the private key lives in secure hardware (TEE or StrongBox). */
    val isHardwareBacked: Boolean,
    val isStrongBox: Boolean,
)

/** Raised when the key can no longer be used, e.g. biometrics were re-enrolled. The user must re-register the device. */
class DeviceKeyInvalidatedException(
    cause: Throwable,
) : Exception(cause)

/**
 * The device signing key. It signs approvals and Vault writes, and every use needs the user to authenticate
 * (BiometricPrompt with a CryptoObject). The private key never leaves the Keystore.
 */
interface DeviceKeyManager {
    /** Creates the key if it does not exist yet (idempotent) and returns its public info. */
    fun ensureKey(): DeviceKeyInfo

    /**
     * A [Signature] initialised for signing, to hand to BiometricPrompt as a CryptoObject. After the user
     * authenticates, call update(payload) and sign() on it.
     * @throws DeviceKeyInvalidatedException if the key was invalidated and must be re-created.
     */
    fun newSigningSignature(): Signature

    /** Removes the key (sign-out, account deletion). */
    fun deleteKey()
}
