package com.pambilabs.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One agent task. Its id equals the id of the chat message that carries its card. */
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val status: String,
    /** What the task is waiting for (a choice, an approval or a payment), as JSON. Null when nothing is needed. */
    val promptJson: String?,
    val updatedAtMillis: Long,
)

/** One line of the live timeline, in plain language. */
@Entity(
    tableName = "task_steps",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("taskId")],
)
data class TaskStepEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val taskId: String,
    val text: String,
    val atMillis: Long,
)
