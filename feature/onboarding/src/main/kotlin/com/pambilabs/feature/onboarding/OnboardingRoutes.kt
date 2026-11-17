package com.pambilabs.feature.onboarding

import kotlinx.serialization.Serializable

/** Type-safe onboarding routes. Argument names double as SavedStateHandle keys. */
@Serializable
data object LanguageDestination

@Serializable
data object PhoneDestination

/** Carries only the opaque challenge id and a masked number. The full phone number is never a nav argument. */
@Serializable
data class OtpDestination(
    val challengeId: String,
    val maskedPhone: String,
    val resendAfterSeconds: Int,
)

@Serializable
data object NameDestination

@Serializable
data object ConsentDestination
