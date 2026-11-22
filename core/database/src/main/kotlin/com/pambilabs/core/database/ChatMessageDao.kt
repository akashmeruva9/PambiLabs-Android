package com.pambilabs.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages WHERE chatId = :chatId ORDER BY createdAtMillis ASC, id ASC")
    fun observe(chatId: String): Flow<List<ChatMessageEntity>>

    @Query(
        "SELECT c.id AS id, c.title AS title, c.updatedAtMillis AS updatedAtMillis, " +
            "(SELECT m.text FROM chat_messages m WHERE m.chatId = c.id " +
            "ORDER BY m.createdAtMillis DESC, m.id DESC LIMIT 1) AS lastText, " +
            "(SELECT m.taskStatus FROM chat_messages m WHERE m.chatId = c.id AND m.taskStatus IS NOT NULL " +
            "ORDER BY m.createdAtMillis DESC, m.id DESC LIMIT 1) AS taskStatus " +
            "FROM chats c ORDER BY c.updatedAtMillis DESC, c.id DESC",
    )
    fun observeChats(): Flow<List<ChatSummaryRow>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChatIfMissing(chat: ChatEntity)

    @Query("UPDATE chats SET updatedAtMillis = :atMillis WHERE id = :id")
    suspend fun touchChat(
        id: String,
        atMillis: Long,
    )

    @Query("UPDATE chats SET title = :title WHERE id = :id AND title = ''")
    suspend fun setTitleIfEmpty(
        id: String,
        title: String,
    )

    @Query("SELECT COUNT(*) FROM chat_messages WHERE chatId = :chatId")
    suspend fun messageCount(chatId: String): Int

    @Query(
        "SELECT text FROM chat_messages WHERE chatId = :chatId AND sender = '${SenderValue.USER}' " +
            "ORDER BY createdAtMillis ASC, id ASC LIMIT 1",
    )
    suspend fun firstUserText(chatId: String): String?

    @Query("SELECT MAX(createdAtMillis) FROM chat_messages WHERE chatId = :chatId")
    suspend fun lastActivity(chatId: String): Long?

    @Query("DELETE FROM tasks WHERE id IN (SELECT id FROM chat_messages WHERE chatId = :chatId)")
    suspend fun deleteTasksOf(chatId: String)

    @Query("DELETE FROM chat_messages WHERE chatId = :chatId")
    suspend fun deleteMessages(chatId: String)

    @Query("DELETE FROM chats WHERE id = :chatId")
    suspend fun deleteChat(chatId: String)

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

    @Query("DELETE FROM chats")
    suspend fun clearChats()
}
