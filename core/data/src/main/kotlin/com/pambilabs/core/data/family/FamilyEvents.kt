package com.pambilabs.core.data.family

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What changed, from the stream's `family` event. Only kinds and IDs; the details are fetched over the API. */
data class FamilyEvent(
    /** link, alert, digest, proposal, help, reply, reconsent, scope_request, or a kind added later. */
    val kind: String,
    val linkId: String?,
    val id: String?,
)

/**
 * Tells the family screens and the simple home that something changed, so they fetch again. The app has no push
 * handling yet, so this (while the stream is open) and refreshing when a screen opens are how updates arrive.
 */
@Singleton
class FamilyEvents
    @Inject
    constructor() {
        private val events =
            MutableSharedFlow<FamilyEvent>(extraBufferCapacity = BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        val changes: SharedFlow<FamilyEvent> = events.asSharedFlow()

        fun emit(event: FamilyEvent) {
            events.tryEmit(event)
        }

        private companion object {
            const val BUFFER = 16
        }
    }
