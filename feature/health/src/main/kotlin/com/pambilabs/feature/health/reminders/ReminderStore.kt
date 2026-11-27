package com.pambilabs.feature.health.reminders

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What the phone keeps so reminders ring offline and come back after a restart. */
@Serializable
data class ReminderCache(
    val courses: List<ReminderCourse> = emptyList(),
    /** The alarms set now: key to when it rings (epoch millis). */
    val scheduled: Map<String, Long> = emptyMap(),
)

interface ReminderStore {
    suspend fun read(): ReminderCache

    suspend fun write(cache: ReminderCache)

    /** Off by default: reminders say only "Time for your medicine". */
    val showNames: Flow<Boolean>

    suspend fun showNamesNow(): Boolean

    suspend fun setShowNames(show: Boolean)
}

/** Kept in the app's own storage (never backed up: the app turns backup off). */
internal class DataStoreReminderStore(
    private val store: DataStore<Preferences>,
    private val json: Json,
) : ReminderStore {
    override suspend fun read(): ReminderCache {
        val text = store.data.first()[CACHE] ?: return ReminderCache()
        return try {
            json.decodeFromString(ReminderCache.serializer(), text)
        } catch (_: SerializationException) {
            ReminderCache()
        } catch (_: IllegalArgumentException) {
            ReminderCache()
        }
    }

    override suspend fun write(cache: ReminderCache) {
        store.edit { it[CACHE] = json.encodeToString(ReminderCache.serializer(), cache) }
    }

    override val showNames: Flow<Boolean> = store.data.map { it[SHOW_NAMES] ?: false }

    override suspend fun showNamesNow(): Boolean = showNames.first()

    override suspend fun setShowNames(show: Boolean) {
        store.edit { it[SHOW_NAMES] = show }
    }

    companion object {
        private val CACHE = stringPreferencesKey("cache")
        private val SHOW_NAMES = booleanPreferencesKey("show_names")

        fun create(context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("medicine_reminders") }
    }
}
