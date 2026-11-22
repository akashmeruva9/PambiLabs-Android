package com.pambilabs.core.data.voice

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
internal class DataStoreSpeakReplies
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : SpeakReplies {
        override val enabled: Flow<Boolean> = dataStore.data.map { it[SPEAK] ?: true }

        override suspend fun isEnabled(): Boolean = enabled.first()

        override suspend fun setEnabled(value: Boolean) {
            dataStore.edit { it[SPEAK] = value }
        }

        private companion object {
            val SPEAK = booleanPreferencesKey("speak_replies")
        }
    }
