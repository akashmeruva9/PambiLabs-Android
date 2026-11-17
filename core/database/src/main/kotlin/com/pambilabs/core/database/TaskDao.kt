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
}
