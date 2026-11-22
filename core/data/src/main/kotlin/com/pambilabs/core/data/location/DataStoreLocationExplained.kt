package com.pambilabs.core.data.location

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DataStoreLocationExplained
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : LocationExplained {
        override suspend fun isExplained(): Boolean = dataStore.data.first()[EXPLAINED] ?: false

        override suspend fun markExplained() {
            dataStore.edit { it[EXPLAINED] = true }
        }

        private companion object {
            val EXPLAINED = booleanPreferencesKey("location_explained")
        }
    }
