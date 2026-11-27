package com.pambilabs.feature.health

import androidx.compose.runtime.Immutable
import com.pambilabs.core.data.health.LineEdit
import com.pambilabs.core.data.health.LineField
import com.pambilabs.core.data.health.PrescriptionLine
import com.pambilabs.core.data.health.Reorder
import com.pambilabs.core.data.health.Timing

/**
 * One line while the user checks it. A field Pambi could not read starts empty: the app never fills it in, the
 * user types what the paper says (or asks their pharmacist).
 */
@Immutable
data class EditableLine(
    /** Stable while editing, so the list keeps each row's state. */
    val key: Long,
    val asWritten: String? = null,
    val medicine: String = "",
    val strength: String = "",
    val form: String? = null,
    val dose: String = "",
    val frequency: String = "",
    val timing: Timing? = null,
    val durationDays: String = "",
    /** The fields that could not be read. They stay marked until the user fills them in. */
    val unclear: Set<LineField> = emptySet(),
    /** Read with low confidence: the whole line is marked for checking. */
    val lowConfidence: Boolean = false,
    val reorder: Reorder = Reorder.Ok,
) {
    /** Still marked: an unclear field left empty, or a low-confidence line. */
    fun isMarked(field: LineField): Boolean = field in unclear && valueOf(field).isBlank()

    val needsCheck: Boolean get() = lowConfidence || unclear.any { isMarked(it) }

    private fun valueOf(field: LineField): String =
        when (field) {
            LineField.Medicine -> medicine
            LineField.Strength -> strength
            LineField.Dose -> dose
            LineField.Frequency -> frequency
            LineField.Timing -> timing?.name.orEmpty()
            LineField.DurationDays -> durationDays
        }

    fun toEdit(): LineEdit =
        LineEdit(
            medicine = medicine.trim(),
            asWritten = asWritten,
            strength = strength.trim().ifEmpty { null },
            form = form,
            dose = dose.trim().ifEmpty { null },
            frequency = frequency.trim().ifEmpty { null },
            timing = timing,
            durationDays = durationDays.trim().toIntOrNull()?.takeIf { it > 0 },
        )

    companion object {
        fun from(
            line: PrescriptionLine,
            key: Long,
        ): EditableLine {
            fun keep(
                field: LineField,
                value: String?,
            ): String = if (field in line.unclear) "" else value.orEmpty()
            return EditableLine(
                key = key,
                asWritten = line.asWritten,
                medicine = keep(LineField.Medicine, line.medicine),
                strength = keep(LineField.Strength, line.strength),
                form = line.form,
                dose = keep(LineField.Dose, line.dose),
                frequency = keep(LineField.Frequency, line.frequency),
                timing = if (LineField.Timing in line.unclear) null else line.timing,
                durationDays = keep(LineField.DurationDays, line.durationDays?.toString()),
                unclear = line.unclear,
                lowConfidence = line.lowConfidence,
                reorder = line.reorder,
            )
        }
    }
}

/** A change to one field of a line. */
sealed interface LineChange {
    data class Medicine(
        val value: String,
    ) : LineChange

    data class Strength(
        val value: String,
    ) : LineChange

    data class Dose(
        val value: String,
    ) : LineChange

    data class Frequency(
        val value: String,
    ) : LineChange

    data class TimingOf(
        val value: Timing?,
    ) : LineChange

    data class Days(
        val value: String,
    ) : LineChange
}

internal fun EditableLine.apply(change: LineChange): EditableLine =
    when (change) {
        is LineChange.Medicine -> copy(medicine = change.value.take(MAX_MEDICINE_INPUT))
        is LineChange.Strength -> copy(strength = change.value.take(MAX_FIELD))
        is LineChange.Dose -> copy(dose = change.value.take(MAX_FIELD))
        is LineChange.Frequency -> copy(frequency = change.value.take(MAX_FIELD))
        is LineChange.TimingOf -> copy(timing = change.value)
        is LineChange.Days -> copy(durationDays = change.value.filter { it.isDigit() }.take(MAX_DAYS_DIGITS))
    }

private const val MAX_MEDICINE_INPUT = 80
private const val MAX_FIELD = 40
private const val MAX_DAYS_DIGITS = 3
