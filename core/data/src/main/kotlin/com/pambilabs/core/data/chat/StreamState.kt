package com.pambilabs.core.data.chat

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

/**
 * Where the live stream left off, so a restart continues instead of replaying, and which chat message owns the
 * task card for the backend's current task (the backend only exposes its latest task).
 */
internal data class StreamSnapshot(
    val lastEventId: String? = null,
    val taskId: String? = null,
    /** The id of the chat message that carries the task's card. The app's screens call it the task id. */
    val ownerId: String? = null,
)

internal interface StreamState {
    suspend fun read(): StreamSnapshot

    suspend fun write(snapshot: StreamSnapshot)

    suspend fun clear()
}

internal class DataStoreStreamState(
    private val dataStore: DataStore<Preferences>,
) : StreamState {
    override suspend fun read(): StreamSnapshot {
        val prefs = dataStore.data.first()
        return StreamSnapshot(prefs[LAST_EVENT], prefs[TASK], prefs[OWNER])
    }

    override suspend fun write(snapshot: StreamSnapshot) {
        dataStore.edit {
            put(it, LAST_EVENT, snapshot.lastEventId)
            put(it, TASK, snapshot.taskId)
            put(it, OWNER, snapshot.ownerId)
        }
    }

    override suspend fun clear() = write(StreamSnapshot())

    private fun put(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        key: Preferences.Key<String>,
        value: String?,
    ) {
        if (value == null) prefs.remove(key) else prefs[key] = value
    }

    private companion object {
        val LAST_EVENT = stringPreferencesKey("stream_last_event")
        val TASK = stringPreferencesKey("stream_task")
        val OWNER = stringPreferencesKey("stream_owner")
    }
}
