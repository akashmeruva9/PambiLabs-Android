package com.pambilabs.feature.family

import androidx.fragment.app.FragmentActivity
import com.pambilabs.core.data.account.DeviceRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.security.BiometricAuthenticator
import com.pambilabs.core.security.BiometricResult
import com.pambilabs.core.security.DeviceKeyInvalidatedException
import com.pambilabs.core.security.DeviceKeyManager
import com.pambilabs.core.security.SignResult
import javax.inject.Inject

/** Why the owner's device did not sign. Each maps to plain words; nothing was sent. */
enum class SignProblem {
    /** The user closed the prompt. Not an error: nothing is shown. */
    Cancelled,
    NoScreenLock,
    LockedOut,

    /** Fingerprints changed, so the phone's key was renewed. The user tries again. */
    KeyRenewed,
    Failed,
}

sealed interface SignOutcome {
    data class Signed(
        val signatureBase64: String,
    ) : SignOutcome

    data class NotSigned(
        val problem: SignProblem,
    ) : SignOutcome
}

/** What the screen passes in to show the prompt: the activity and the prompt's words. */
data class SignPrompt(
    val activity: FragmentActivity,
    val title: String,
    val subtitle: String?,
)

/**
 * Signs a family message with the same Keystore key and the same prompt as approvals (ADR 001). The prompt allows the
 * screen lock as a fallback (Android 11+), because worn fingerprints are common in older people.
 */
class FamilySigner
    @Inject
    constructor(
        private val deviceKey: DeviceKeyManager,
        private val devices: DeviceRepository,
        private val authenticator: BiometricAuthenticator,
    ) {
        suspend fun sign(
            prompt: SignPrompt,
            message: ByteArray,
        ): SignOutcome {
            val signature =
                try {
                    deviceKey.ensureKey()
                    deviceKey.newSigningSignature()
                } catch (_: DeviceKeyInvalidatedException) {
                    return SignOutcome.NotSigned(if (renew()) SignProblem.KeyRenewed else SignProblem.Failed)
                }
            return when (
                val r =
                    authenticator.sign(
                        prompt.activity,
                        prompt.title,
                        prompt.subtitle,
                        signature,
                        message,
                    )
            ) {
                is SignResult.Signed -> {
                    SignOutcome.Signed(r.signatureBase64)
                }

                is SignResult.NotSigned -> {
                    SignOutcome.NotSigned(
                        when (r.reason) {
                            BiometricResult.Canceled -> SignProblem.Cancelled
                            BiometricResult.Unavailable -> SignProblem.NoScreenLock
                            BiometricResult.LockedOut -> SignProblem.LockedOut
                            else -> SignProblem.Failed
                        },
                    )
                }
            }
        }

        private suspend fun renew(): Boolean {
            deviceKey.deleteKey()
            val key = deviceKey.ensureKey()
            return devices.registerDevice(key.publicKeyBase64, key.isHardwareBacked) is AuthResult.Success
        }
    }

fun SignProblem.message(): UiText? =
    when (this) {
        SignProblem.Cancelled -> null
        SignProblem.NoScreenLock -> text(R.string.family_sign_no_screen_lock)
        SignProblem.LockedOut -> text(R.string.family_sign_locked_out)
        SignProblem.KeyRenewed -> text(R.string.family_sign_key_renewed)
        SignProblem.Failed -> text(R.string.family_sign_failed)
    }
