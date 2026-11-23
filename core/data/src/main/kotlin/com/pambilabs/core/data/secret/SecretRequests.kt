package com.pambilabs.core.data.secret

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What a site needs from the user before Pambi can carry on. */
enum class SecretKind { Otp, Login }

/**
 * A request for a one-time code or a site login, opened by the backend. What the user enters goes straight to
 * the waiting task (never into the chat), and no model sees it. [text] is the backend's own wording.
 */
data class SecretRequest(
    val taskId: String,
    val kind: SecretKind,
    val host: String,
    val text: String,
)

/** The request the app is showing a secure box for, if any. One at a time: the newest replaces the last. */
@Singleton
class SecretRequests
    @Inject
    constructor() {
        private val current = MutableStateFlow<SecretRequest?>(null)
        val request: StateFlow<SecretRequest?> = current.asStateFlow()

        fun open(request: SecretRequest) {
            current.value = request
        }

        fun close(taskId: String) {
            current.compareAndSet(current.value?.takeIf { it.taskId == taskId }, null)
        }
    }
