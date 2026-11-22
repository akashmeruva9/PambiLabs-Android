package com.pambilabs.core.data.account

/** A postal address the user chose to save. */
data class SavedPlace(
    val label: String,
    val line: String,
    val city: String,
    val pincode: String,
    /** The backend's id; null before the address is saved. */
    val id: String? = null,
    /** Whether the address was pinned to a position, so Pambi can tell when the user is near it. */
    val pinned: Boolean = false,
)
