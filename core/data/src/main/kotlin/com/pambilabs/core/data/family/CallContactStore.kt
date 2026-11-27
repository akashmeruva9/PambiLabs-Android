package com.pambilabs.core.data.family

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pambilabs.core.data.session.SecretBox
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The person the simple home's "Call" and "Help" tiles dial, picked by the owner from their own contacts. */
data class CallContact(
    val name: String,
    val number: String,
)

/**
 * Kept on this phone only, encrypted under a Keystore key. The backend never sends a helper's phone number; the
 * owner picks the contact with the system picker, so the app needs no contacts permission.
 */
interface CallContactStore {
    val contact: Flow<CallContact?>

    suspend fun save(contact: CallContact)

    suspend fun clear()
}

internal class EncryptedCallContactStore(
    private val dataStore: DataStore<Preferences>,
    private val box: SecretBox,
) : CallContactStore {
    private val json = Json { ignoreUnknownKeys = true }

    override val contact: Flow<CallContact?> =
        dataStore.data.map { p ->
            val sealed = p[KEY]?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
            val plain = sealed?.let { box.decrypt(it) } ?: return@map null
            runCatching { json.decodeFromString(Stored.serializer(), plain.decodeToString()) }
                .getOrNull()
                ?.let { CallContact(it.name, it.number) }
        }

    override suspend fun save(contact: CallContact) {
        val number = contact.number.filter { it.isDigit() || it == '+' }
        if (number.isEmpty()) return
        val plain = json.encodeToString(Stored.serializer(), Stored(contact.name.trim(), number))
        val sealed = Base64.encodeToString(box.encrypt(plain.encodeToByteArray()), Base64.NO_WRAP)
        dataStore.edit { it[KEY] = sealed }
    }

    override suspend fun clear() {
        dataStore.edit { it.remove(KEY) }
    }

    suspend fun current(): CallContact? = contact.first()

    @Serializable
    private data class Stored(
        val name: String,
        val number: String,
    )

    private companion object {
        val KEY = stringPreferencesKey("family_call_contact")
    }
}
