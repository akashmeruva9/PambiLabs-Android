package com.pambilabs.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeTask(id: String): Flow<TaskEntity?>

    @Query("SELECT * FROM task_steps WHERE taskId = :id ORDER BY atMillis ASC, rowId ASC")
    fun observeSteps(id: String): Flow<List<TaskStepEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getTask(id: String): TaskEntity?

    @Query("UPDATE tasks SET status = :status, promptJson = :promptJson, updatedAtMillis = :atMillis WHERE id = :id")
    suspend fun update(
        id: String,
        status: String,
        promptJson: String?,
        atMillis: Long,
    )

    @Insert
    suspend fun insertStep(step: TaskStepEntity)

    /** Tasks waiting for the user (an answer, a review or an approval), newest first, with the chat each is in. */
    @Query(
        "SELECT t.id AS id, t.title AS title, t.promptJson AS promptJson, m.chatId AS chatId, m.taskRef AS taskRef, " +
            "t.updatedAtMillis AS updatedAtMillis FROM tasks t JOIN chat_messages m ON m.id = t.id " +
            "WHERE t.status = '${TaskStatusValue.NEEDS_YOU}' ORDER BY t.updatedAtMillis DESC",
    )
    fun observeWaiting(): Flow<List<WaitingTaskRow>>

    /** The backend's id of the task whose card is on message [id]; null when unknown. */
    @Query("SELECT taskRef FROM chat_messages WHERE id = :id")
    suspend fun taskRef(id: String): String?
}

/** A task waiting for the user, as the simple home's "Needs you" tile needs it. */
data class WaitingTaskRow(
    val id: String,
    val title: String,
    val promptJson: String?,
    val chatId: String,
    val taskRef: String?,
    val updatedAtMillis: Long,
)
