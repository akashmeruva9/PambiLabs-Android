package com.pambilabs.core.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class AndroidKeystoreDeviceKeyManager
    @Inject
    constructor() : DeviceKeyManager {
        private val keyStore: KeyStore get() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

        @Synchronized
        override fun ensureKey(): DeviceKeyInfo {
            if (!keyStore.containsAlias(KEY_ALIAS)) createKey()
            return describeKey()
        }

        override fun newSigningSignature(): Signature {
            val privateKey =
                keyStore.getKey(KEY_ALIAS, null) as? PrivateKey
                    ?: error("Device key missing; call ensureKey() first")
            return try {
                Signature.getInstance(SIGNATURE_ALGORITHM).apply { initSign(privateKey) }
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw DeviceKeyInvalidatedException(e)
            }
        }

        @Synchronized
        override fun deleteKey() {
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }

        private fun createKey() {
            // StrongBox first (API 28+); phones without it fall back to the TEE-backed Keystore.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    generate(strongBox = true)
                    return
                } catch (_: StrongBoxUnavailableException) {
                    // fall through
                }
            }
            generate(strongBox = false)
        }

        private fun generate(strongBox: Boolean) {
            val spec =
                KeyGenParameterSpec
                    .Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec(CURVE))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    // Every signature needs a fresh user authentication; this is what gates approvals.
                    .setUserAuthenticationRequired(true)
                    .setInvalidatedByBiometricEnrollment(true)
                    .apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            // timeout 0 = authenticate for each use. Strong biometric, or device PIN as a fallback.
                            setUserAuthenticationParameters(
                                0,
                                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            setUserAuthenticationValidityDurationSeconds(-1)
                        }
                        if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true)
                    }.build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE).run {
                initialize(spec)
                generateKeyPair()
            }
        }

        private fun describeKey(): DeviceKeyInfo {
            val publicKey = keyStore.getCertificate(KEY_ALIAS).publicKey
            val publicKeyBase64 = Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)
            val privateKey = keyStore.getKey(KEY_ALIAS, null) as PrivateKey
            val keyInfo =
                KeyFactory
                    .getInstance(privateKey.algorithm, ANDROID_KEYSTORE)
                    .getKeySpec(privateKey, KeyInfo::class.java)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val level = keyInfo.securityLevel
                DeviceKeyInfo(
                    publicKeyBase64 = publicKeyBase64,
                    isHardwareBacked = level != KeyProperties.SECURITY_LEVEL_SOFTWARE,
                    isStrongBox = level == KeyProperties.SECURITY_LEVEL_STRONGBOX,
                )
            } else {
                @Suppress("DEPRECATION")
                DeviceKeyInfo(
                    publicKeyBase64 = publicKeyBase64,
                    isHardwareBacked = keyInfo.isInsideSecureHardware,
                    // StrongBox reporting needs API 31; unknown below that.
                    isStrongBox = false,
                )
            }
        }

        private companion object {
            const val ANDROID_KEYSTORE = "AndroidKeyStore"
            const val KEY_ALIAS = "pambi_device_signing_key"
            const val CURVE = "secp256r1"
            const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
        }
    }
