package com.pambilabs.core.data.screen

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DataStoreBubblePrefs
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : BubblePrefs {
        override val enabled: Flow<Boolean> = dataStore.data.map { it[ENABLED] ?: false }
        override val consentGiven: Flow<Boolean> = dataStore.data.map { it[CONSENT] ?: false }

        override suspend fun setEnabled(value: Boolean) {
            dataStore.edit { it[ENABLED] = value }
        }

        override suspend fun setConsentGiven(value: Boolean) {
            dataStore.edit { it[CONSENT] = value }
        }

        private companion object {
            val ENABLED = booleanPreferencesKey("bubble_enabled")
            val CONSENT = booleanPreferencesKey("bubble_consent")
        }
    }
