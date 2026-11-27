package com.pambilabs.feature.family.link

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.FamilyLimits
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyQr
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.FamilySigning
import com.pambilabs.core.data.family.FamilyVerb
import com.pambilabs.core.data.family.RedeemedInvite
import com.pambilabs.core.data.voice.LocalSpeaker
import com.pambilabs.feature.family.CallCheck
import com.pambilabs.feature.family.FamilySigner
import com.pambilabs.feature.family.SignOutcome
import com.pambilabs.feature.family.SignPrompt
import com.pambilabs.feature.family.UiText
import com.pambilabs.feature.family.message
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

enum class SetupStep {
    /** "Point at Riya's phone": the camera. */
    Scan,

    /** The warning before a code can be typed: only family, never on a call. */
    CodeWarning,
    CodeEntry,
    Redeeming,

    /** Who this is and what they will see, with a switch for each. */
    Consent,
    Signing,
    Done,
}

data class LinkSetupUiState(
    val step: SetupStep = SetupStep.Scan,
    /** The last thing scanned was not a Pambi family code (it was not sent). */
    val scanNotFamily: Boolean = false,
    /** The phone is in a call, or the owner said they are on one: the code box stays shut. */
    val onCall: Boolean = false,
    val code: String = "",
    val redeemed: RedeemedInvite? = null,
    val scopes: Set<String> = emptySet(),
    val problem: UiText? = null,
    /** The link once accepted: active (QR) or cooling off (code). */
    val linked: FamilyLink? = null,
    val declined: Boolean = false,
) {
    val canSubmitCode: Boolean get() = FamilyQr.normalizeCode(code) != null && step == SetupStep.CodeEntry
}

/**
 * The owner links a helper: scan their QR (or, after a warning, type their code), hear who it is, choose what they
 * see, then say yes with biometrics and the device key. Nothing is pre-ticked beyond the documented defaults, which
 * are shown with their switches.
 */
@HiltViewModel
class LinkSetupViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val family: FamilyRepository,
        private val signer: FamilySigner,
        private val speaker: LocalSpeaker,
        private val callCheck: CallCheck,
    ) : ViewModel() {
        private val startWithCode: Boolean = savedStateHandle.get<Boolean>("startWithCode") ?: false
        private val state =
            MutableStateFlow(LinkSetupUiState(step = if (startWithCode) SetupStep.CodeWarning else SetupStep.Scan))
        val uiState: StateFlow<LinkSetupUiState> = state.asStateFlow()

        /** A value from the camera. Only a well-formed family code is ever sent; anything else is ignored. */
        fun onScanned(value: String) {
            if (state.value.step != SetupStep.Scan) return
            val qr = FamilyQr.parse(value)
            if (qr == null) {
                if (!state.value.scanNotFamily) state.update { it.copy(scanNotFamily = true) }
                return
            }
            state.update { it.copy(step = SetupStep.Redeeming, scanNotFamily = false, problem = null) }
            viewModelScope.launch { onRedeemed(family.redeemQr(qr), back = SetupStep.Scan) }
        }

        fun onUseCode() = state.update { it.copy(step = SetupStep.CodeWarning, onCall = false, problem = null) }

        fun onUseCamera() = state.update { it.copy(step = SetupStep.Scan, problem = null, scanNotFamily = false) }

        /** The answer to "Are you on a call right now?". The phone is asked as well; either one keeps the box shut. */
        fun onCallAnswer(saidOnCall: Boolean) {
            val onCall = saidOnCall || callCheck.inCall()
            state.update {
                if (onCall) it.copy(onCall = true) else it.copy(onCall = false, step = SetupStep.CodeEntry)
            }
        }

        fun onCodeChanged(value: String) {
            val digits = value.filter { it in '0'..'9' }.take(FamilyLimits.CODE_DIGITS)
            state.update { it.copy(code = digits, problem = null) }
        }

        fun onSubmitCode() {
            if (!state.value.canSubmitCode) return
            // Checked again just before sending: a call may have started while typing.
            if (callCheck.inCall()) {
                state.update { it.copy(step = SetupStep.CodeWarning, onCall = true) }
                return
            }
            val code = state.value.code
            state.update { it.copy(step = SetupStep.Redeeming, problem = null) }
            viewModelScope.launch { onRedeemed(family.redeemCode(code), back = SetupStep.CodeEntry) }
        }

        private fun onRedeemed(
            result: FamilyResult<RedeemedInvite>,
            back: SetupStep,
        ) {
            when (result) {
                is FamilyResult.Success -> {
                    val consent = result.value.consent
                    // The documented defaults, shown with their switches; nothing else is on.
                    val defaults = consent.defaults.filter { it in consent.available && it !in FamilyScopes.NOT_YET }
                    state.update {
                        it.copy(step = SetupStep.Consent, redeemed = result.value, scopes = defaults.toSet())
                    }
                }

                is FamilyResult.Failure -> {
                    state.update { it.copy(step = back, problem = result.error.message(), code = "") }
                }
            }
        }

        fun onToggleScope(
            scope: String,
            on: Boolean,
        ) {
            if (scope in FamilyScopes.NOT_YET || scope == FamilyScopes.SOS) return
            state.update { it.copy(scopes = if (on) it.scopes + scope else it.scopes - scope) }
        }

        /** Yes: biometrics, then the device signs exactly the scopes on screen, then it is sent. */
        fun onAccept(prompt: SignPrompt) {
            val s = state.value
            val redeemed = s.redeemed ?: return
            if (s.step != SetupStep.Consent) return
            state.update { it.copy(step = SetupStep.Signing, problem = null) }
            viewModelScope.launch {
                val link = redeemed.link
                val version = redeemed.consent.version
                val message = FamilySigning.message(link.id, FamilyVerb.Accept, s.scopes, version)
                when (val signed = signer.sign(prompt, message)) {
                    is SignOutcome.NotSigned -> {
                        state.update { it.copy(step = SetupStep.Consent, problem = signed.problem.message()) }
                    }

                    is SignOutcome.Signed -> {
                        when (val r = family.accept(link.id, s.scopes, null, version, signed.signatureBase64)) {
                            is FamilyResult.Success -> {
                                state.update { it.copy(step = SetupStep.Done, linked = r.value) }
                            }

                            is FamilyResult.Failure -> {
                                state.update {
                                    it.copy(
                                        step = SetupStep.Consent,
                                        problem = r.error.message(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        /** No: the link is declined, quietly. */
        fun onDecline() {
            val redeemed = state.value.redeemed ?: return
            viewModelScope.launch {
                family.decline(redeemed.link.id)
                state.update { it.copy(declined = true) }
            }
        }

        fun speak(
            text: String,
            locale: Locale,
        ) = speaker.speak(text, locale)

        fun stopSpeaking() = speaker.stop()

        override fun onCleared() = speaker.stop()
    }
