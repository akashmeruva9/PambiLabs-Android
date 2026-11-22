package com.pambilabs.core.data.location

/** What a map service could say about where the phone is. Every part may be empty. */
data class AddressGuess(
    val line: String,
    val city: String,
    val pincode: String,
)

/** Turns where the phone is into a street address, to prefill the "add an address" form. */
interface AddressLookup {
    /** The address at the phone's current position, or null with no permission, no signal or nothing found. */
    suspend fun here(): AddressGuess?
}

/** The pieces of a geocoder answer, kept apart from the Android class so the choosing can be tested. */
data class AddressParts(
    val featureName: String? = null,
    val thoroughfare: String? = null,
    val subLocality: String? = null,
    val locality: String? = null,
    val subAdminArea: String? = null,
    val postalCode: String? = null,
    val countryCode: String? = null,
    val firstLine: String? = null,
)

private val PINCODE = Regex("^[1-9][0-9]{5}$")

/** Picks the house/street/area, the city and a valid PIN code. Only India is understood; anything else is null. */
internal fun AddressParts.toGuess(): AddressGuess? {
    if (countryCode != null && !countryCode.equals("IN", ignoreCase = true)) return null
    val parts =
        listOf(featureName, thoroughfare, subLocality)
            .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
    // "12" and "12, MG Road" read well; a feature name that merely repeats the street does not need adding.
    val line = parts.joinToString(", ").ifEmpty { firstLine?.substringBefore(",")?.trim().orEmpty() }
    val city = (locality ?: subAdminArea)?.trim().orEmpty()
    val pincode = postalCode?.trim()?.takeIf { PINCODE.matches(it) }.orEmpty()
    if (line.isEmpty() && city.isEmpty() && pincode.isEmpty()) return null
    return AddressGuess(line, city, pincode)
}
