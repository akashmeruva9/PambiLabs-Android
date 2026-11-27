package com.pambilabs.core.data.health

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Why the emergency card is shown. [Distress] puts Tele-MANAS first. */
enum class EmergencyReason { Medical, Distress }

/**
 * The emergency card to show over whatever screen is open. Raised on the phone from what the user typed (no
 * network, no model) or by the backend's `emergency` field on a reply. Only the user closes it.
 */
@Singleton
class EmergencyAlerts
    @Inject
    constructor() {
        private val shown = MutableStateFlow<EmergencyReason?>(null)
        val current: StateFlow<EmergencyReason?> = shown.asStateFlow()

        /** Distress is never replaced by a medical card: Tele-MANAS stays first once it is needed. */
        fun raise(reason: EmergencyReason) {
            shown.value = if (shown.value == EmergencyReason.Distress) EmergencyReason.Distress else reason
        }

        fun dismiss() {
            shown.value = null
        }
    }

/** Health events from the stream: a prescription photo has been read (`event: prescription`). */
@Singleton
class HealthEvents
    @Inject
    constructor() {
        private val read = MutableSharedFlow<String>(extraBufferCapacity = BUFFER)

        /** The ids of prescriptions that have just been read (or failed). */
        val prescriptionRead: SharedFlow<String> = read.asSharedFlow()

        fun onPrescriptionRead(id: String) {
            read.tryEmit(id)
        }

        private companion object {
            const val BUFFER = 16
        }
    }
