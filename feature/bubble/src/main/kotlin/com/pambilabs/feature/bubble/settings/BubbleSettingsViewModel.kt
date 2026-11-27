package com.pambilabs.feature.bubble.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.feature.bubble.BubbleController
import com.pambilabs.feature.bubble.BubbleSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Which screen the bubble's settings show. */
enum class BubbleStage {
    /** Not read yet. */
    Loading,

    /** The notice: what is captured, what is kept (nothing), and "Turn on". */
    Notice,

    /** Agreed; the phone's permissions are still needed. */
    Setup,

    /** The bubble is on. */
    On,
}

data class BubbleSettingsUiState(
    val stage: BubbleStage = BubbleStage.Loading,
    val overlayAllowed: Boolean = false,
    val showXiaomiStep: Boolean = false,
    val turningOn: Boolean = false,
    val failed: Boolean = false,
)

@HiltViewModel
class BubbleSettingsViewModel
    @Inject
    constructor(
        private val prefs: BubblePrefs,
        private val controller: BubbleController,
        private val system: BubbleSystem,
    ) : ViewModel() {
        private val overlay = MutableStateFlow(system.canDrawOverlays())
        private val local = MutableStateFlow(BubbleSettingsUiState(showXiaomiStep = system.needsXiaomiPopupSwitch()))
        private val _state = MutableStateFlow(BubbleSettingsUiState())
        val state: StateFlow<BubbleSettingsUiState> = _state.asStateFlow()

        init {
            viewModelScope.launch {
                combine(prefs.consentGiven, prefs.enabled, overlay, local) { consent, enabled, allowed, l ->
                    l.copy(
                        overlayAllowed = allowed,
                        stage =
                            when {
                                !consent -> BubbleStage.Notice
                                enabled && allowed -> BubbleStage.On
                                else -> BubbleStage.Setup
                            },
                    )
                }.collect { _state.value = it }
            }
        }

        /** The user came back (from the phone's settings, perhaps): look at the permission again. */
        fun refresh() {
            val allowed = system.canDrawOverlays()
            overlay.value = allowed
            // Agreed and now allowed: the bubble comes up without another tap.
            if (allowed && _state.value.stage == BubbleStage.Setup) {
                viewModelScope.launch { controller.start() }
            }
        }

        /** The user's own tap on "Turn on" under the notice. Nothing is pre-ticked; nothing turns on by itself. */
        fun onTurnOn() {
            if (local.value.turningOn) return
            local.update { it.copy(turningOn = true, failed = false) }
            viewModelScope.launch {
                val ok = controller.giveConsent()
                local.update { it.copy(turningOn = false, failed = !ok) }
                if (ok && system.canDrawOverlays()) controller.start()
            }
        }

        /** Shows the bubble again (it was removed by the phone, or Setup finished). */
        fun onShowBubble() {
            viewModelScope.launch { controller.start() }
        }

        fun onTurnOff() = controller.turnOff()

        fun overlayIntent() = system.overlaySettingsIntent()

        fun xiaomiIntent() = system.xiaomiPermissionsIntent()
    }
