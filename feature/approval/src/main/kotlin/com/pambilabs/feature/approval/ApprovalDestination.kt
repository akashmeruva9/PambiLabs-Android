package com.pambilabs.feature.approval

import kotlinx.serialization.Serializable

@Serializable
data class ApprovalDestination(
    val taskId: String,
)

/** The same approval, as the big simple-mode screen. */
@Serializable
data class SimpleApprovalDestination(
    val taskId: String,
)
