package com.pambilabs.core.data.auth

/** A valid Indian mobile number (10 digits, starting 6-9). Never log this; it is PII. */
@JvmInline
value class PhoneNumber private constructor(
    val nationalNumber: String,
) {
    val e164: String get() = "+91$nationalNumber"

    companion object {
        const val LENGTH = 10

        /**
         * Reduces pasted or typed text to at most [LENGTH] national digits, dropping a
         * leading "+91"/"91" or "0".
         */
        fun normalizeInput(raw: String): String {
            val digits = raw.filter { it in '0'..'9' }
            val national =
                when {
                    digits.length > LENGTH && digits.startsWith("91") -> digits.drop(2)
                    digits.length > LENGTH && digits.startsWith("0") -> digits.drop(1)
                    else -> digits
                }
            return national.take(LENGTH)
        }

        fun parse(raw: String): PhoneNumber? {
            val national = normalizeInput(raw)
            return if (national.length == LENGTH && national[0] in '6'..'9') PhoneNumber(national) else null
        }
    }
}
