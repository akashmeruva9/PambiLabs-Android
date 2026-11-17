package com.pambilabs.feature.approval

import kotlinx.serialization.Serializable

@Serializable
data class ApprovalDestination(
    val taskId: String,
)
