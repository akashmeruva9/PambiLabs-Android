package com.pambilabs.feature.health

import kotlinx.serialization.Serializable

/** The health home. [entry] is where the user came from (Explore, a link), one of [HealthEntry]. */
@Serializable
data class HealthDestination(
    val entry: String? = null,
)

/** One prescription: reading, checking and the actions on a confirmed one. */
@Serializable
data class PrescriptionDestination(
    val id: String,
)

/** Reminder times proposed for [prescriptionId] (when given) and every medicine course. */
@Serializable
data class MedicineScheduleDestination(
    val prescriptionId: String? = null,
)

/** Ways into the health home. */
object HealthEntry {
    /** Opens the camera for a new prescription at once. */
    const val CAMERA = "camera"

    /** Opens the add-a-prescription choices. */
    const val ADD = "add"
    const val SCHEDULE = "schedule"
    const val EMERGENCY = "emergency"
    const val REORDER = "reorder"
}
