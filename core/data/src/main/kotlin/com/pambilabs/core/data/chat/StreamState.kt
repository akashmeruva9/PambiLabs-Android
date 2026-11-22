package com.pambilabs.core.data.chat

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** The task a chat is working on: the backend's id for it, and the chat message that carries its card. */
@Serializable
internal data class ChatTaskRef(
    val taskId: String,
    /** The id of the chat message that carries the task's card. The app's screens call it the task id. */
    val ownerId: String,
)

/**
 * Where the live stream left off, so a restart continues instead of replaying, and, for each chat, which message
 * owns the card of the backend's current task in it (the backend only exposes a chat's latest task).
 */
internal data class StreamSnapshot(
    val lastEventId: String? = null,
    /** Chat id to its current task. */
    val chats: Map<String, ChatTaskRef> = emptyMap(),
) {
    fun with(
        chatId: String,
        ref: ChatTaskRef,
    ) = copy(chats = chats + (chatId to ref))
}

internal interface StreamState {
    suspend fun read(): StreamSnapshot

    suspend fun write(snapshot: StreamSnapshot)

    suspend fun clear()
}

internal class DataStoreStreamState(
    private val dataStore: DataStore<Preferences>,
) : StreamState {
    private val json = Json { ignoreUnknownKeys = true }
    private val chatsSerializer = MapSerializer(String.serializer(), ChatTaskRef.serializer())

    override suspend fun read(): StreamSnapshot {
        val prefs = dataStore.data.first()
        val chats =
            prefs[CHATS]?.let { runCatching { json.decodeFromString(chatsSerializer, it) }.getOrNull() }
                ?: legacy(prefs)
        return StreamSnapshot(prefs[LAST_EVENT], chats)
    }

    /** Before there were chats the one task was kept under two keys; it belongs to the original conversation. */
    private fun legacy(prefs: Preferences): Map<String, ChatTaskRef> {
        val task = prefs[TASK]
        val owner = prefs[OWNER]
        return if (task != null && owner != null) {
            mapOf(com.pambilabs.core.database.DEFAULT_CHAT_ID to ChatTaskRef(task, owner))
        } else {
            emptyMap()
        }
    }

    override suspend fun write(snapshot: StreamSnapshot) {
        dataStore.edit {
            if (snapshot.lastEventId == null) it.remove(LAST_EVENT) else it[LAST_EVENT] = snapshot.lastEventId
            it[CHATS] = json.encodeToString(chatsSerializer, snapshot.chats)
            it.remove(TASK)
            it.remove(OWNER)
        }
    }

    override suspend fun clear() = write(StreamSnapshot())

    private companion object {
        val LAST_EVENT = stringPreferencesKey("stream_last_event")
        val CHATS = stringPreferencesKey("stream_chats")
        val TASK = stringPreferencesKey("stream_task")
        val OWNER = stringPreferencesKey("stream_owner")
    }
}
