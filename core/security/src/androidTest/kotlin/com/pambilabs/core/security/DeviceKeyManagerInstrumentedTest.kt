package com.pambilabs.core.security

import android.util.Base64
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec

/** Runs on a real device or emulator: the Android Keystore does not exist on the JVM. */
class DeviceKeyManagerInstrumentedTest {
    private val manager: DeviceKeyManager = AndroidKeystoreDeviceKeyManager()

    @Before
    fun setUp() = manager.deleteKey()

    @After
    fun tearDown() = manager.deleteKey()

    @Test
    fun ensureKey_returnsAValidP256PublicKey() {
        val info = manager.ensureKey()

        val der = Base64.decode(info.publicKeyBase64, Base64.NO_WRAP)
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))
        assertEquals("EC", key.algorithm)
    }

    @Test
    fun ensureKey_isIdempotent() {
        val first = manager.ensureKey()
        val second = manager.ensureKey()

        assertEquals(first.publicKeyBase64, second.publicKeyBase64)
    }

    @Test
    fun key_isHardwareBacked() {
        assertTrue("Private key must live in secure hardware", manager.ensureKey().isHardwareBacked)
    }

    @Test
    fun newSigningSignature_isReadyForBiometricPrompt() {
        manager.ensureKey()
        assertNotNull(manager.newSigningSignature())
    }

    @Test
    fun signingWithoutUserAuthentication_isRefused() {
        manager.ensureKey()
        val signature = manager.newSigningSignature()
        signature.update(byteArrayOf(1, 2, 3))

        val refused =
            try {
                signature.sign()
                false
            } catch (_: java.security.SignatureException) {
                true
            }
        assertTrue("A key that signs without authentication would defeat approvals", refused)
    }

    @Test
    fun deleteKey_removesIt() {
        manager.ensureKey()
        manager.deleteKey()

        val failed =
            try {
                manager.newSigningSignature()
                false
            } catch (_: IllegalStateException) {
                true
            }
        assertTrue(failed)
    }
}
