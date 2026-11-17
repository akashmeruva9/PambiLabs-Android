package com.pambilabs.core.security

import androidx.fragment.app.FragmentActivity
import java.security.Signature

enum class BiometricResult {
    Success,

    /** The user dismissed the prompt. Not an error. */
    Canceled,

    /** Too many wrong attempts; the user must wait or use the device PIN. */
    LockedOut,

    /** No screen lock or biometric is set up, so nothing can be protected. */
    Unavailable,

    Error,
}

/** Asks the user to prove it is them: strong biometric, or the device PIN/pattern as a fallback. */
interface BiometricAuthenticator {
    fun isAvailable(): Boolean

    suspend fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String?,
    ): BiometricResult

    /**
     * Shows the prompt tied to the device key: the key only unlocks if the user authenticates just now.
     * [signature] must come from [DeviceKeyManager.newSigningSignature]. On success [payload] is signed.
     */
    suspend fun sign(
        activity: FragmentActivity,
        title: String,
        subtitle: String?,
        signature: Signature,
        payload: ByteArray,
    ): SignResult
}

sealed interface SignResult {
    /** The signature, Base64 (no wrap). */
    data class Signed(
        val signatureBase64: String,
    ) : SignResult

    data class NotSigned(
        val reason: BiometricResult,
    ) : SignResult
}
