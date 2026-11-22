package com.pambilabs.core.data.account

/**
 * The UPI app a saved UPI ID belongs to. Pambi cannot read a UPI ID out of these apps (they offer no way to), so
 * the user types it once; picking the app only suggests its usual handle and tells them where payment requests
 * will arrive.
 */
enum class UpiApp(
    internal val backendName: String,
    /** The handle this app usually gives, offered as a hint; banks' own handles vary. */
    val usualHandle: String,
) {
    PhonePe("phonepe", "ybl"),
    GooglePay("gpay", "okaxis"),
    Paytm("paytm", "ptyes"),
    Bhim("bhim", "upi"),
    Other("other", ""),
    ;

    internal companion object {
        fun fromBackend(name: String): UpiApp = entries.firstOrNull { it.backendName == name } ?: Other
    }
}

/** A saved UPI ID as the app sees it: masked ("as•••@ybl"). The whole ID stays on the backend. */
data class SavedUpi(
    val masked: String,
    val app: UpiApp,
)

private val UPI_ID = Regex("[a-z0-9][a-z0-9._-]{1,254}@[a-z][a-z0-9]{1,63}")

/** The same check the backend makes, so a typo is caught before anything is sent. */
fun isUpiId(raw: String): Boolean = UPI_ID.matches(raw.trim().lowercase())
