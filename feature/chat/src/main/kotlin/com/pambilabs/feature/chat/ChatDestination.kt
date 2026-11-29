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
    /** Start listening at once (the bubble's "Talk to Pambi"), if the microphone is allowed. */
    val listen: Boolean = false,
)

/** The final page of a task, opened in the app's own browser for review. */
@Serializable
data class ReviewDestination(
    val taskId: String,
)
