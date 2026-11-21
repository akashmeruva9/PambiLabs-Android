package com.pambilabs.core.data.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

/**
 * What the app must keep to stay signed in: the two tokens the backend issued, and which of the user's devices
 * is this one. Never the user's credentials for other sites (those live only in the backend vault).
 * Treat every field as a secret: never log it.
 */
@Serializable
internal data class StoredSession(
    val access: String,
    val refresh: String,
    /** The backend's ID for this device's signing key, once registered. */
    val deviceId: String? = null,
    /** The public key that [deviceId] was registered for, so registering the same key again is a no-op. */
    val devicePublicKey: String? = null,
)

internal interface SessionStore {
    val isSignedIn: Flow<Boolean>

    suspend fun read(): StoredSession?

    suspend fun write(session: StoredSession)

    /** Changes the stored session if there is one. */
    suspend fun update(transform: (StoredSession) -> StoredSession)

    suspend fun clear()
}

/** Encrypts and decrypts with a key that never leaves secure storage. */
internal interface SecretBox {
    fun encrypt(plain: ByteArray): ByteArray

    /** Null when it cannot be read (key gone, data altered): the caller treats that as signed out. */
    fun decrypt(sealed: ByteArray): ByteArray?
}

/** Tokens at rest are ciphertext in DataStore, under a Keystore key. */
internal class EncryptedSessionStore(
    private val dataStore: DataStore<Preferences>,
    private val box: SecretBox,
) : SessionStore {
    private val json = Json { ignoreUnknownKeys = true }

    override val isSignedIn: Flow<Boolean> = dataStore.data.map { it[SIGNED_IN] ?: false }

    override suspend fun read(): StoredSession? {
        val sealed = dataStore.data.first()[BLOB] ?: return null
        val plain = runCatching { box.decrypt(Base64.getDecoder().decode(sealed)) }.getOrNull() ?: return null
        return runCatching { json.decodeFromString(StoredSession.serializer(), plain.decodeToString()) }.getOrNull()
    }

    override suspend fun write(session: StoredSession) {
        val sealed = box.encrypt(json.encodeToString(StoredSession.serializer(), session).encodeToByteArray())
        dataStore.edit {
            it[BLOB] = Base64.getEncoder().encodeToString(sealed)
            it[SIGNED_IN] = true
        }
    }

    override suspend fun update(transform: (StoredSession) -> StoredSession) {
        read()?.let { write(transform(it)) }
    }

    override suspend fun clear() {
        dataStore.edit {
            it.remove(BLOB)
            it[SIGNED_IN] = false
        }
    }

    private companion object {
        val BLOB = stringPreferencesKey("session_blob")
        val SIGNED_IN = booleanPreferencesKey("signed_in")
    }
}
