package com.pambilabs.feature.health

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.health.EmergencyAlerts
import com.pambilabs.core.data.health.EmergencyReason
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.PrescriptionSummary
import com.pambilabs.feature.health.reminders.MedicineReminders
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject

enum class HomePhase { Loading, Consent, Ready, Error }

/** A one-off thing for the screen to do, cleared once done. */
sealed interface HomeEffect {
    data class OpenPrescription(
        val id: String,
    ) : HomeEffect

    data object OpenSchedule : HomeEffect

    data object OpenCamera : HomeEffect
}

@Immutable
data class HealthHomeUiState(
    val phase: HomePhase = HomePhase.Loading,
    val loadError: HealthError? = null,
    val readerOn: Boolean = true,
    val prescriptions: List<PrescriptionSummary> = emptyList(),
    val courseCount: Int = 0,
    /** The soonest reminder, the hero of the home; null when none is due. */
    val nextDose: NextDose? = null,
    val showNames: Boolean = false,
    val savingConsent: Boolean = false,
    val uploading: Boolean = false,
    val askingAdd: Boolean = false,
    val confirmingWithdraw: Boolean = false,
    val message: HealthError? = null,
    val withdrawn: Boolean = false,
    val effect: HomeEffect? = null,
)

@HiltViewModel
class HealthHomeViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val repository: HealthRepository,
        private val reminders: MedicineReminders,
        private val photos: PrescriptionPhotos,
        private val emergencies: EmergencyAlerts,
    ) : ViewModel() {
        private val state = MutableStateFlow(HealthHomeUiState())
        val uiState: StateFlow<HealthHomeUiState> = state.asStateFlow()

        /** Where the user came from; acted on once, after the page has loaded. */
        private var entry: String? = savedStateHandle.get<String>("entry")

        /** The same keys are used when the same file is sent again, so a retry never makes a second copy. */
        private var keys: Pair<String, String>? = null

        init {
            viewModelScope.launch { reminders.showNames.collect { show -> state.update { it.copy(showNames = show) } } }
            if (entry == HealthEntry.EMERGENCY) {
                emergencies.raise(EmergencyReason.Medical)
                entry = null
            }
            refresh()
        }

        fun refresh() {
            viewModelScope.launch {
                if (state.value.phase != HomePhase.Ready) state.update { it.copy(phase = HomePhase.Loading) }
                when (val status = repository.status()) {
                    is HealthResult.Failure -> {
                        showFailure(status.error)
                    }

                    is HealthResult.Success -> {
                        if (!status.value.consentGiven) {
                            state.update { it.copy(phase = HomePhase.Consent, readerOn = status.value.readerOn) }
                        } else {
                            state.update { it.copy(readerOn = status.value.readerOn) }
                            load()
                        }
                    }
                }
            }
        }

        private suspend fun load() {
            when (val list = repository.prescriptions()) {
                is HealthResult.Failure -> {
                    showFailure(list.error)
                }

                is HealthResult.Success -> {
                    state.update {
                        it.copy(phase = HomePhase.Ready, loadError = null, prescriptions = list.value)
                    }
                    followEntry()
                }
            }
            // The courses also set the phone's alarms, so this runs after every visit.
            (reminders.sync() as? HealthResult.Success)?.let { courses ->
                state.update {
                    it.copy(
                        courseCount = courses.value.size,
                        nextDose = NextDose.from(courses.value, ZonedDateTime.now()),
                    )
                }
            }
        }

        private fun showFailure(error: HealthError) {
            if (error == HealthError.ConsentNeeded) {
                state.update { it.copy(phase = HomePhase.Consent) }
            } else if (state.value.phase == HomePhase.Ready) {
                state.update { it.copy(message = error) }
            } else {
                state.update { it.copy(phase = HomePhase.Error, loadError = error) }
            }
        }

        private fun followEntry() {
            val effect =
                when (entry) {
                    HealthEntry.CAMERA -> {
                        HomeEffect.OpenCamera
                    }

                    HealthEntry.SCHEDULE -> {
                        HomeEffect.OpenSchedule
                    }

                    // Reordering starts from a checked prescription: the newest one, when there is one.
                    HealthEntry.REORDER -> {
                        state.value.prescriptions
                            .firstOrNull { it.confirmed }
                            ?.let { HomeEffect.OpenPrescription(it.id) }
                    }

                    else -> {
                        null
                    }
                }
            if (entry == HealthEntry.ADD) state.update { it.copy(askingAdd = true) }
            entry = null
            if (effect != null) state.update { it.copy(effect = effect) }
        }

        /** The user tapped "I agree" themselves. Nothing is agreed for them. */
        fun onAgree() {
            if (state.value.savingConsent) return
            state.update { it.copy(savingConsent = true, message = null) }
            viewModelScope.launch {
                when (val r = repository.giveConsent()) {
                    is HealthResult.Success -> {
                        state.update { it.copy(savingConsent = false, phase = HomePhase.Loading, withdrawn = false) }
                        load()
                    }

                    is HealthResult.Failure -> {
                        state.update { it.copy(savingConsent = false, message = r.error) }
                    }
                }
            }
        }

        fun onAddClicked() = state.update { it.copy(askingAdd = true) }

        fun onAddDismissed() = state.update { it.copy(askingAdd = false) }

        /** A photo was taken or a file picked; null when the user backed out. */
        fun onPicked(uri: String?) {
            state.update { it.copy(askingAdd = false) }
            if (uri == null || state.value.uploading) return
            state.update { it.copy(uploading = true, message = null) }
            viewModelScope.launch {
                when (val prepared = photos.prepare(uri)) {
                    is Prepared.Problem -> {
                        state.update { it.copy(uploading = false, message = prepared.problem.toError()) }
                    }

                    is Prepared.Ready -> {
                        upload(prepared.file)
                    }
                }
            }
        }

        private suspend fun upload(file: PreparedFile) {
            val (uploadKey, readKey) = keys ?: (UUID.randomUUID().toString() to UUID.randomUUID().toString())
            keys = uploadKey to readKey
            val label = LABEL_PREFIX + DateTimeFormatter.ISO_LOCAL_DATE.format(LocalDate.now())
            when (
                val r =
                    repository.addPrescription(uploadKey, readKey, file.bytes, file.mimeType, file.name, label)
            ) {
                is HealthResult.Success -> {
                    keys = null
                    photos.keep(r.value, file)
                    state.update { it.copy(uploading = false, effect = HomeEffect.OpenPrescription(r.value)) }
                }

                is HealthResult.Failure -> {
                    // A refused file will not be accepted with the same keys either; a dropped connection can be.
                    if (r.error != HealthError.Network) keys = null
                    state.update { it.copy(uploading = false, message = r.error) }
                    if (r.error == HealthError.ConsentNeeded) state.update { it.copy(phase = HomePhase.Consent) }
                }
            }
        }

        fun onShowNames(show: Boolean) {
            viewModelScope.launch { reminders.setShowNames(show) }
        }

        fun onEmergency() = emergencies.raise(EmergencyReason.Medical)

        fun onWithdrawClicked() = state.update { it.copy(confirmingWithdraw = true) }

        fun onWithdrawDismissed() = state.update { it.copy(confirmingWithdraw = false) }

        fun onWithdrawConfirmed() {
            state.update { it.copy(confirmingWithdraw = false, savingConsent = true) }
            viewModelScope.launch {
                when (val r = repository.withdrawConsent()) {
                    is HealthResult.Success -> {
                        reminders.clear()
                        photos.forgetAll()
                        state.update {
                            HealthHomeUiState(
                                phase = HomePhase.Consent,
                                readerOn = it.readerOn,
                                showNames = it.showNames,
                                withdrawn = true,
                            )
                        }
                    }

                    is HealthResult.Failure -> {
                        state.update { it.copy(savingConsent = false, message = r.error) }
                    }
                }
            }
        }

        fun onMessageShown() = state.update { it.copy(message = null, withdrawn = false) }

        fun onEffectHandled() = state.update { it.copy(effect = null) }

        private companion object {
            /** The Files label the contract asks for ("Prescription <date>"); a label, not shown text. */
            const val LABEL_PREFIX = "Prescription "
        }
    }
