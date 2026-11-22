package com.pambilabs.core.data.location

/** Where the phone is, as the backend needs it. Never stored on the phone. */
data class DeviceLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
)

/** Reads the phone's position, only while the app is in use and only if the user allowed it. */
interface LocationProvider {
    /** True when the user has allowed the app to read the location. */
    fun hasPermission(): Boolean

    /** The current position, or null with no permission, no signal, or after a few seconds of trying. */
    suspend fun current(): DeviceLocation?
}

/** Remembers that the user has been told why the app wants the location, so it asks once. */
interface LocationExplained {
    suspend fun isExplained(): Boolean

    suspend fun markExplained()
}
