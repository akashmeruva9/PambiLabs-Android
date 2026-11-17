package com.pambilabs.core.security

import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.Signature
import java.security.SignatureException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

@Singleton
internal class AndroidBiometricAuthenticator
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : BiometricAuthenticator {
        override fun isAvailable(): Boolean = canAuthenticate(UNLOCK_AUTHENTICATORS)

        override suspend fun authenticate(
            activity: FragmentActivity,
            title: String,
            subtitle: String?,
        ): BiometricResult {
            if (!isAvailable()) return BiometricResult.Unavailable
            return prompt(activity, title, subtitle, UNLOCK_AUTHENTICATORS, crypto = null).first
        }

        override suspend fun sign(
            activity: FragmentActivity,
            title: String,
            subtitle: String?,
            signature: Signature,
            payload: ByteArray,
        ): SignResult {
            if (!canAuthenticate(SIGNING_AUTHENTICATORS)) return SignResult.NotSigned(BiometricResult.Unavailable)
            val (result, unlocked) =
                prompt(activity, title, subtitle, SIGNING_AUTHENTICATORS, BiometricPrompt.CryptoObject(signature))
            if (result != BiometricResult.Success) return SignResult.NotSigned(result)
            val authorised = unlocked?.signature ?: return SignResult.NotSigned(BiometricResult.Error)
            return try {
                authorised.update(payload)
                SignResult.Signed(Base64.encodeToString(authorised.sign(), Base64.NO_WRAP))
            } catch (_: SignatureException) {
                SignResult.NotSigned(BiometricResult.Error)
            }
        }

        private fun canAuthenticate(authenticators: Int) =
            BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

        private suspend fun prompt(
            activity: FragmentActivity,
            title: String,
            subtitle: String?,
            authenticators: Int,
            crypto: BiometricPrompt.CryptoObject?,
        ): Pair<BiometricResult, BiometricPrompt.CryptoObject?> =
            suspendCancellableCoroutine { continuation ->
                val callback =
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (continuation.isActive) {
                                continuation.resume(BiometricResult.Success to result.cryptoObject)
                            }
                        }

                        override fun onAuthenticationError(
                            errorCode: Int,
                            errString: CharSequence,
                        ) {
                            if (continuation.isActive) continuation.resume(errorCode.toResult() to null)
                        }
                        // onAuthenticationFailed (a wrong finger) keeps the prompt open, so nothing to do.
                    }
                val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
                val info =
                    BiometricPrompt.PromptInfo
                        .Builder()
                        .setTitle(title)
                        .setSubtitle(subtitle)
                        .setAllowedAuthenticators(authenticators)
                        .build()
                if (crypto != null) prompt.authenticate(info, crypto) else prompt.authenticate(info)
                continuation.invokeOnCancellation { prompt.cancelAuthentication() }
            }

        private fun Int.toResult(): BiometricResult =
            when (this) {
                BiometricPrompt.ERROR_USER_CANCELED,
                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                BiometricPrompt.ERROR_CANCELED,
                -> BiometricResult.Canceled

                BiometricPrompt.ERROR_LOCKOUT,
                BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
                -> BiometricResult.LockedOut

                BiometricPrompt.ERROR_NO_BIOMETRICS,
                BiometricPrompt.ERROR_HW_NOT_PRESENT,
                BiometricPrompt.ERROR_HW_UNAVAILABLE,
                -> BiometricResult.Unavailable

                else -> BiometricResult.Error
            }

        private companion object {
            /** Opening the Vault: biometric, or the screen lock as a fallback. */
            const val UNLOCK_AUTHENTICATORS = BIOMETRIC_STRONG or DEVICE_CREDENTIAL

            /**
             * Signing is tied to the Keystore key. Android only allows the screen-lock fallback with a key
             * below API 30 if the key is biometric-only, so there it is strong biometric only.
             */
            val SIGNING_AUTHENTICATORS: Int =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    BIOMETRIC_STRONG or DEVICE_CREDENTIAL
                } else {
                    BIOMETRIC_STRONG
                }
        }
    }
