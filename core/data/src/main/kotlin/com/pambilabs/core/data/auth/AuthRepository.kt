package com.pambilabs.core.data.auth

/** Why an auth call failed. The UI maps each to a plain-language message with a next step. */
enum class AuthError { Network, InvalidCode, CodeExpired, TooManyAttempts, Unknown }

sealed interface AuthResult<out T> {
    data class Success<T>(
        val value: T,
    ) : AuthResult<T>

    data class Failure(
        val error: AuthError,
    ) : AuthResult<Nothing>
}

data class OtpChallenge(
    val id: String,
    /** Safe to display, e.g. "+91 98••• ••210". The full number never leaves the repository. */
    val maskedPhone: String,
    val resendAfterSeconds: Int,
    val codeLength: Int = DEFAULT_CODE_LENGTH,
) {
    companion object {
        const val DEFAULT_CODE_LENGTH = 6
    }
}

interface AuthRepository {
    suspend fun requestOtp(phone: PhoneNumber): AuthResult<OtpChallenge>

    suspend fun resendOtp(challengeId: String): AuthResult<OtpChallenge>

    suspend fun verifyOtp(
        challengeId: String,
        code: String,
    ): AuthResult<Unit>
}
