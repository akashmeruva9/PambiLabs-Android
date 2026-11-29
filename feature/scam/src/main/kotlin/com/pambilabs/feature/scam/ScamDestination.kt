package com.pambilabs.feature.scam

import kotlinx.serialization.Serializable

/** The "Is this a scam?" screen, opened from Explore. */
@Serializable
data object ScamDestination

/**
 * The bubble's "Report scam": opens the screen-help verdict [checkId] here and the "Report it with Pambi" sheet on
 * it, filled from the check. The user confirms the report; the task then stops at the portal's Submit (rules §1A).
 */
@Serializable
data class ScamReportDestination(
    val checkId: String,
)
