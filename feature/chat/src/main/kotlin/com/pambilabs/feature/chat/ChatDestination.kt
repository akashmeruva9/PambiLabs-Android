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

/**
 * A task's page in the app's own browser: the final page for review, or, with [takeover], the page where the user does
 * a step only they may do (a CAPTCHA, a password) and hands it back with Done.
 */
@Serializable
data class ReviewDestination(
    val taskId: String,
    val takeover: Boolean = false,
)
