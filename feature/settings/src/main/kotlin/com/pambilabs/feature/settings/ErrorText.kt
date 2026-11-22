package com.pambilabs.feature.settings

import androidx.annotation.StringRes
import com.pambilabs.core.data.auth.AuthError

/** Every error says what happened and what to do next. */
@StringRes
internal fun AuthError.messageRes(): Int =
    when (this) {
        AuthError.Network -> R.string.settings_error_network
        else -> R.string.settings_error_unknown
    }
