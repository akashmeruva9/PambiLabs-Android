package com.pambilabs.core.data.connections

import java.time.Instant

/** What a site is used for. Values the app does not know yet show as [Other]. */
enum class ConnectionKind {
    Groceries,
    RestaurantFood,
    Medicines,
    Shopping,
    Bus,
    Flight,
    Train,
    Stay,
    Ride,
    Tickets,
    Other,
}

/** How Pambi can use a place. A value the app does not know yet is [Unknown] and is treated as unusable. */
enum class ConnectionHow { Web, AppOnly, Unknown }

/** An app or site Pambi knows, and what it keeps for it. Never carries a secret value. */
data class Connection(
    /** The registrable domain; empty for an app-only place. */
    val site: String,
    val name: String,
    val kinds: List<ConnectionKind>,
    val how: ConnectionHow,
    /** The company has an official agent API that Pambi will use once access is granted. */
    val officialComingSoon: Boolean,
    /** False when the user switched it off: Pambi then never opens it, compares it or logs in to it. */
    val enabled: Boolean,
    /** Pambi keeps the site's browser cookies. That holds a login if the user logged in, but does not prove it. */
    val sessionSaved: Boolean,
    /** When the site said the session ends; null when there is none or it has no end date. */
    val sessionExpiresAt: Instant?,
    val passwordSaved: Boolean,
) {
    /** Only web sites can be switched on or off, or given a login. */
    val isWebSite: Boolean get() = how == ConnectionHow.Web && site.isNotEmpty()
    val hasLogin: Boolean get() = sessionSaved || passwordSaved
}

/** A saved password or detail. The value never comes back from the backend; only its label and hint do. */
data class SavedSecret(
    val id: String,
    val label: String,
    val hint: String,
    val createdAt: Instant?,
)

/** A document Pambi may attach to a form. There is no download: the user has the original. */
data class SavedFile(
    val id: String,
    val label: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: Instant?,
)

/** A document the user picked, before it is uploaded. Its contents are not read until the upload. */
data class PickedFile(
    val uri: String,
    val name: String,
    val mimeType: String,
    /** Null when the phone cannot tell. */
    val sizeBytes: Long?,
)

/** Why a call failed. The screen maps each to a plain-language message with a next step. */
enum class ConnectionsError {
    Network,
    SignedOut,

    /** It is not there any more (removed elsewhere), or the site is not in the list. */
    NotFound,

    /** The request was refused as malformed (a value too long, an app-only place). */
    Invalid,

    /** A card number, CVV, UPI PIN, ATM PIN or Aadhaar number: these are never stored (HTTP 422). */
    NeverStored,

    /** The file is over the 10 MiB limit. */
    TooLarge,

    /** Not a PDF, JPEG, PNG or WebP file. */
    UnsupportedType,

    /** The limit of saved items is reached (30 files, 50 details). */
    Full,

    /** The file has nothing in it. */
    EmptyFile,

    /** The phone could not read the picked file (moved, deleted, or the app lost access to it). */
    FileUnreadable,
    Unknown,
}

sealed interface ConnectionsResult<out T> {
    data class Success<T>(
        val value: T,
    ) : ConnectionsResult<T>

    data class Failure(
        val error: ConnectionsError,
    ) : ConnectionsResult<Nothing>
}

/** The backend's limits (docs/app-api.md), checked on the phone first so the user hears sooner. */
object ConnectionLimits {
    const val MAX_USERNAME = 256
    const val MAX_PASSWORD = 256
    const val MAX_SECRET_LABEL = 40
    const val MAX_SECRET_VALUE = 512
    const val MAX_SECRET_HINT = 120
    const val MAX_FILE_LABEL = 40
    const val MAX_FILE_NAME = 120
    const val MAX_FILE_BYTES: Long = 10L * 1024 * 1024

    /** The only types the backend keeps. */
    val FILE_TYPES: List<String> = listOf("application/pdf", "image/jpeg", "image/png", "image/webp")
}
