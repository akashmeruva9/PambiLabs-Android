package com.pambilabs.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages ORDER BY createdAtMillis ASC, id ASC")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: ChatMessageEntity)

    @Query("SELECT * FROM chat_messages WHERE id = :id")
    suspend fun get(id: String): ChatMessageEntity?

    @Query("UPDATE chat_messages SET sendState = :state WHERE id = :id")
    suspend fun setSendState(
        id: String,
        state: String,
    )

    @Query("UPDATE chat_messages SET taskStatus = :status, taskStep = :step WHERE id = :id")
    suspend fun updateTask(
        id: String,
        status: String,
        step: String?,
    )

    /** Outbox: user messages not yet delivered, oldest first so order is preserved. */
    @Query(
        "SELECT * FROM chat_messages WHERE sender = '${SenderValue.USER}' " +
            "AND sendState IN ('${SendStateValue.PENDING}', '${SendStateValue.SENDING}') " +
            "ORDER BY createdAtMillis ASC, id ASC",
    )
    suspend fun outbox(): List<ChatMessageEntity>

    /** A crash mid-send leaves rows in SENDING; put them back so the next flush retries (idempotent). */
    @Query(
        "UPDATE chat_messages SET sendState = '${SendStateValue.PENDING}' " +
            "WHERE sendState = '${SendStateValue.SENDING}'",
    )
    suspend fun resetInterruptedSends()

    @Query("DELETE FROM chat_messages")
    suspend fun clear()
}
