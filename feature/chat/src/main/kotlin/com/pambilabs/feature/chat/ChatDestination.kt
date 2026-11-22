package com.pambilabs.feature.chat

import kotlinx.serialization.Serializable

/**
 * One chat. [chatId] is chosen by the phone, so a new chat starts at once, offline too. [initialPrompt] prefills the
 * input (e.g. from Explore); the user still taps Send.
 */
@Serializable
data class ChatDestination(
    val chatId: String,
    val initialPrompt: String? = null,
)
