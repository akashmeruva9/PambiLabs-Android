package com.pambilabs.feature.onboarding

import androidx.annotation.StringRes
import com.pambilabs.core.data.auth.AuthError

/** Every error says what happened and what to do next. */
@StringRes
internal fun AuthError.messageRes(): Int =
    when (this) {
        AuthError.Network -> R.string.onboarding_error_network
        AuthError.InvalidCode -> R.string.onboarding_error_invalid_code
        AuthError.CodeExpired -> R.string.onboarding_error_code_expired
        AuthError.TooManyAttempts -> R.string.onboarding_error_too_many_attempts
        AuthError.Unknown -> R.string.onboarding_error_unknown
    }
