package com.pambilabs.feature.family.owner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.AccessEntry
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyLimits
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.FamilySigning
import com.pambilabs.core.data.family.FamilyVerb
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.feature.family.FamilyClock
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
import java.time.Instant
import javax.inject.Inject

data class WhoHelpsMeUiState(
    val loading: Boolean = true,
    /** The owner's links that are live (waiting, cooling off or active). */
    val helpers: List<FamilyLink> = emptyList(),
    /** What each helper looked at, newest first, by link. */
    val access: Map<String, List<AccessEntry>> = emptyMap(),
    /** A link a change is being sent for; its controls are disabled meanwhile. */
    val busy: String? = null,
    val problem: UiText? = null,
    /** The helper the "Remove?" question is open for. */
    val removing: FamilyLink? = null,
    /** "Tell Riya": off by default, so removing is quiet. */
    val tellHelper: Boolean = false,
    /** Scope requests the owner chose to ignore here (the backend keeps them until answered). */
    val ignored: Set<Pair<String, String>> = emptySet(),
    val now: Instant = Instant.EPOCH,
) {
    fun requestsFor(link: FamilyLink): List<String> =
        link.scopeRequests.filter { (link.id to it) !in ignored && it !in link.scopes }.sorted()
}

/**
 * "Who helps me": every helper, what each sees (switches), what they looked at, and Remove. Narrowing is one tap.
 * Widening (a switch on, or allowing a helper's request) asks for biometrics and the device signature.
 */
@HiltViewModel
class WhoHelpsMeViewModel
    @Inject
    constructor(
        private val family: FamilyRepository,
        private val signer: FamilySigner,
        private val events: FamilyEvents,
        private val clock: FamilyClock,
    ) : ViewModel() {
        private val state = MutableStateFlow(WhoHelpsMeUiState(now = clock.now()))
        val uiState: StateFlow<WhoHelpsMeUiState> = state.asStateFlow()

        init {
            refresh()
            viewModelScope.launch { events.changes.collect { refresh() } }
        }

        fun refresh() {
            viewModelScope.launch {
                when (val r = family.links()) {
                    is FamilyResult.Success -> {
                        val mine = r.value.filter { it.role == LinkRole.Owner && it.state.isLive }
                        state.update { it.copy(loading = false, helpers = mine, now = clock.now()) }
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(loading = false, problem = r.error.message()) }
                    }
                }
            }
            viewModelScope.launch {
                val entries = (family.accessLog() as? FamilyResult.Success)?.value ?: return@launch
                state.update { s -> s.copy(access = entries.groupBy { it.linkId }) }
            }
        }

        /** A switch changed. Off is sent at once; on needs the owner's biometrics and signature. */
        fun onToggle(
            link: FamilyLink,
            scope: String,
            on: Boolean,
            prompt: SignPrompt,
        ) {
            if (scope == FamilyScopes.SOS || scope in FamilyScopes.NOT_YET) return
            val next = if (on) link.scopes + scope else link.scopes - scope
            change(link, next, prompt)
        }

        fun onAllowRequest(
            link: FamilyLink,
            scope: String,
            prompt: SignPrompt,
        ) = change(link, link.scopes + scope, prompt)

        fun onIgnoreRequest(
            link: FamilyLink,
            scope: String,
        ) = state.update { it.copy(ignored = it.ignored + (link.id to scope)) }

        private fun change(
            link: FamilyLink,
            next: Set<String>,
            prompt: SignPrompt,
        ) {
            if (state.value.busy != null) return
            state.update { it.copy(busy = link.id, problem = null) }
            viewModelScope.launch {
                val result =
                    if (FamilySigning.isWidening(link.scopes, next)) {
                        val version = FamilyLimits.OWNER_CONSENT_VERSION
                        when (
                            val signed =
                                signer.sign(
                                    prompt,
                                    FamilySigning.message(link.id, FamilyVerb.Scopes, next, version),
                                )
                        ) {
                            is SignOutcome.NotSigned -> {
                                state.update { it.copy(busy = null, problem = signed.problem.message()) }
                                return@launch
                            }

                            is SignOutcome.Signed -> {
                                family.widenScopes(link.id, next, version, signed.signatureBase64)
                            }
                        }
                    } else {
                        family.narrowScopes(link.id, next)
                    }
                applied(result)
            }
        }

        /** Code path: the wait is over; the owner says yes again, signed. */
        fun onConfirm(
            link: FamilyLink,
            prompt: SignPrompt,
        ) {
            if (state.value.busy != null) return
            state.update { it.copy(busy = link.id, problem = null) }
            viewModelScope.launch {
                val version = FamilyLimits.OWNER_CONSENT_VERSION
                when (
                    val signed =
                        signer.sign(
                            prompt,
                            FamilySigning.message(link.id, FamilyVerb.Confirm, link.scopes, version),
                        )
                ) {
                    is SignOutcome.NotSigned -> {
                        state.update {
                            it.copy(
                                busy = null,
                                problem = signed.problem.message(),
                            )
                        }
                    }

                    is SignOutcome.Signed -> {
                        applied(
                            family.confirm(link.id, link.scopes, version, signed.signatureBase64),
                        )
                    }
                }
            }
        }

        fun onKeep(link: FamilyLink) = run(link) { family.keep(link.id) }

        fun onReconsent(
            link: FamilyLink,
            keep: Boolean,
        ) = run(link) { family.reconsent(link.id, keep) }

        fun onAskRemove(link: FamilyLink) = state.update { it.copy(removing = link, tellHelper = false) }

        fun onTellHelperChanged(tell: Boolean) = state.update { it.copy(tellHelper = tell) }

        fun onRemoveDismissed() = state.update { it.copy(removing = null) }

        /** Ends the link (or declines one not yet active). Quiet unless the owner ticked "Tell Riya". */
        fun onRemoveConfirmed() {
            val link = state.value.removing ?: return
            val tell = state.value.tellHelper
            state.update { it.copy(removing = null, busy = link.id, problem = null) }
            viewModelScope.launch {
                val result: FamilyResult<*> =
                    if (link.state == com.pambilabs.core.data.family.LinkState.Active) {
                        family.end(link.id, tell)
                    } else {
                        family.decline(link.id)
                    }
                when (result) {
                    is FamilyResult.Success -> {
                        state.update { s -> s.copy(busy = null, helpers = s.helpers.filterNot { it.id == link.id }) }
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(busy = null, problem = result.error.message()) }
                    }
                }
            }
        }

        private fun run(
            link: FamilyLink,
            call: suspend () -> FamilyResult<FamilyLink>,
        ) {
            if (state.value.busy != null) return
            state.update { it.copy(busy = link.id, problem = null) }
            viewModelScope.launch { applied(call()) }
        }

        private fun applied(result: FamilyResult<FamilyLink>) {
            when (result) {
                is FamilyResult.Success -> {
                    val updated = result.value
                    state.update { s ->
                        s.copy(
                            busy = null,
                            now = clock.now(),
                            helpers =
                                s.helpers
                                    .map { if (it.id == updated.id) updated else it }
                                    .filter { it.state.isLive },
                        )
                    }
                }

                is FamilyResult.Failure -> {
                    state.update { it.copy(busy = null, problem = result.error.message()) }
                }
            }
        }
    }
