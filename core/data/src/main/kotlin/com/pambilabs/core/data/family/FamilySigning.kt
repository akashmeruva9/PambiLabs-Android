package com.pambilabs.core.data.family

/** What the owner's device signs to accept, confirm or widen a link (docs/family.md, "The signature"). */
enum class FamilyVerb(
    val wire: String,
) {
    Accept("accept"),
    Confirm("confirm"),
    Scopes("scopes"),
}

object FamilySigning {
    private const val PREFIX = "pambi-family-v1"

    /** The scopes as the signature and the request carry them: without "sos", de-duplicated and sorted. */
    fun signedScopes(scopes: Collection<String>): List<String> =
        scopes
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != FamilyScopes.SOS }
            .distinct()
            .sorted()

    /**
     * The exact bytes signed with the device key: UTF-8 lines joined by "\n", no trailing newline. Must match the
     * backend's message byte for byte, or it answers 403 bad_signature.
     */
    fun message(
        linkId: String,
        verb: FamilyVerb,
        scopes: Collection<String>,
        consentVersion: String,
    ): ByteArray =
        listOf(PREFIX, linkId, verb.wire, signedScopes(scopes).joinToString(","), consentVersion)
            .joinToString("\n")
            .toByteArray(Charsets.UTF_8)

    /** True when [next] turns on anything [current] did not have: that needs biometrics and a signature. */
    fun isWidening(
        current: Collection<String>,
        next: Collection<String>,
    ): Boolean = (signedScopes(next).toSet() - signedScopes(current).toSet()).isNotEmpty()
}

/** A QR value from a helper's "Add a parent" screen: `pambi-family-v1:<invite id>:<secret>`. */
data class FamilyQr(
    val inviteId: String,
    val raw: String,
) {
    companion object {
        private const val PREFIX = "pambi-family-v1"
        private const val MAX_LENGTH = 300
        private val INVITE_ID = Regex("^fin-[A-Za-z0-9_-]{1,80}$")
        private val SECRET = Regex("^[A-Za-z0-9_-]{16,160}$")

        /**
         * Reads a scanned value strictly. Anything else (a payment QR, a website, a value with spaces or extra parts)
         * is null and is never sent to the server.
         */
        fun parse(value: String?): FamilyQr? {
            if (value == null || value.length > MAX_LENGTH) return null
            val parts = value.split(':')
            if (parts.size != 3 || parts[0] != PREFIX) return null
            if (!INVITE_ID.matches(parts[1]) || !SECRET.matches(parts[2])) return null
            return FamilyQr(inviteId = parts[1], raw = value)
        }

        /** An 8-digit code typed by the owner, with spaces or dashes ignored; null if it is not exactly 8 digits. */
        fun normalizeCode(typed: String): String? {
            val digits = typed.filterNot { it == ' ' || it == '-' }
            return digits.takeIf { it.length == FamilyLimits.CODE_DIGITS && it.all { c -> c in '0'..'9' } }
        }
    }
}
