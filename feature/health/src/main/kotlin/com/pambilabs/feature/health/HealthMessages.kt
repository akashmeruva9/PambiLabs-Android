package com.pambilabs.feature.health

import androidx.annotation.StringRes
import com.pambilabs.core.data.health.HealthError

/** Every error in plain words, with what to do next. */
@StringRes
internal fun HealthError.messageRes(): Int =
    when (this) {
        HealthError.Network -> R.string.health_error_network
        HealthError.SignedOut -> R.string.health_error_signed_out
        HealthError.ConsentNeeded -> R.string.health_error_consent
        HealthError.NotConfirmed -> R.string.health_error_not_confirmed
        HealthError.StillReading -> R.string.health_error_still_reading
        HealthError.NotFound -> R.string.health_error_not_found
        HealthError.NoSuchFile -> R.string.health_error_no_file
        HealthError.Invalid -> R.string.health_error_invalid
        HealthError.Full -> R.string.health_error_full
        HealthError.SpeechOff -> R.string.health_error_speech_off
        HealthError.TooLarge -> R.string.health_error_too_large
        HealthError.UnsupportedType -> R.string.health_error_type
        HealthError.Unreadable -> R.string.health_error_unreadable
        HealthError.Unknown -> R.string.health_error_unknown
    }

internal fun PrepareProblem.toError(): HealthError =
    when (this) {
        PrepareProblem.Unreadable -> HealthError.Unreadable
        PrepareProblem.TooLarge -> HealthError.TooLarge
        PrepareProblem.UnsupportedType -> HealthError.UnsupportedType
    }
