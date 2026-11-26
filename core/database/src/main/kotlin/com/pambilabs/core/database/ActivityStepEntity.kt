package com.pambilabs.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * One step of what Pambi did for a task, as the backend's `step` event described it: structured fields only, so the
 * app writes the words in the user's language. A step sent again with the same (task, seq) replaces the earlier one.
 * Values are kept as the backend's strings, so a kind added later never breaks old rows.
 */
@Entity(tableName = "activity_steps", primaryKeys = ["taskId", "seq"])
data class ActivityStepEntity(
    /** The backend's task id. */
    val taskId: String,
    val seq: Int,
    val chatId: String,
    val kind: String,
    val status: String,
    val site: String? = null,
    val query: String? = null,
    /** Pambi's own short note, for a `thinking` step. */
    val text: String? = null,
    val price: String? = null,
    val etaMinutes: Int? = null,
    val action: String? = null,
    val reason: String? = null,
    val rule: String? = null,
    val waiting: String? = null,
    /** The sites of a plan, comma separated. */
    val sites: String? = null,
    val atMillis: Long,
)

@Dao
interface ActivityStepDao {
    @Query("SELECT * FROM activity_steps WHERE chatId = :chatId ORDER BY taskId ASC, seq ASC")
    fun observe(chatId: String): Flow<List<ActivityStepEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(steps: List<ActivityStepEntity>)

    @Query("DELETE FROM activity_steps WHERE chatId = :chatId")
    suspend fun deleteChat(chatId: String)
}
