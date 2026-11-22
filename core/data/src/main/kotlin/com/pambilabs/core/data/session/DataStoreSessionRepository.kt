package com.pambilabs.core.data.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DataStoreSessionRepository
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : SessionRepository {
        // Onboarded only while a session is stored too. Without the session every call is refused,
        // so chat would wait forever: this happens after an upgrade from a build with a fake sign-in,
        // or when the Keystore key is lost. Such a user signs in again.
        override val isOnboarded: Flow<Boolean> =
            dataStore.data.map { (it[ONBOARDED] ?: false) && (it[SIGNED_IN] ?: false) }

        override suspend fun isOnboardedNow(): Boolean = isOnboarded.first()

        override suspend fun markOnboarded() {
            dataStore.edit { it[ONBOARDED] = true }
        }

        override suspend fun markSignedOut() {
            dataStore.edit { it[ONBOARDED] = false }
        }

        private companion object {
            val ONBOARDED = booleanPreferencesKey("onboarded")

            /** Written by the session store; the same key. */
            val SIGNED_IN = booleanPreferencesKey("signed_in")
        }
    }
