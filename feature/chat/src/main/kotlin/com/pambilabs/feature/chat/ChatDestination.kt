package com.pambilabs.feature.chat

import kotlinx.serialization.Serializable

/** [initialPrompt] prefills the input (e.g. from Explore). The user still taps Send. */
@Serializable
data class ChatDestination(
    val initialPrompt: String? = null,
)
