package com.pambilabs.core.emergency

import androidx.annotation.StringRes
import com.pambilabs.core.data.health.EmergencyReason

/** A number on the card. The app's own list: the backend's `emergency` field only says when to show it. */
internal data class EmergencyNumber(
    val number: String,
    @param:StringRes val label: Int,
)

internal object EmergencyNumbers {
    /** India's single emergency number (ERSS). */
    val ALL = EmergencyNumber("112", R.string.emergency_label_all)

    /** Ambulance in most states. */
    val AMBULANCE = EmergencyNumber("108", R.string.emergency_label_ambulance)

    /** Tele-MANAS, the national mental health line, free and open all day. */
    val TELE_MANAS = EmergencyNumber("14416", R.string.emergency_label_telemanas)

    fun forReason(reason: EmergencyReason): List<EmergencyNumber> =
        when (reason) {
            EmergencyReason.Medical -> listOf(ALL, AMBULANCE)
            EmergencyReason.Distress -> listOf(TELE_MANAS, ALL, AMBULANCE)
        }
}
