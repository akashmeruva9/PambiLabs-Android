package com.pambilabs.feature.task

import kotlinx.serialization.Serializable

@Serializable
data class TaskDestination(
    val taskId: String,
)
