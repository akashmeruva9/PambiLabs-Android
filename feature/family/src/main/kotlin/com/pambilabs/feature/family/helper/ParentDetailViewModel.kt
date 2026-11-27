package com.pambilabs.feature.family.helper

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyDigest
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyLimits
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyProposal
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.HelpRequest
import com.pambilabs.core.data.family.HelpState
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.ProposalState
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.UiText
import com.pambilabs.feature.family.message
import com.pambilabs.feature.family.text
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
import javax.inject.Inject

/** How often a suggested job runs. [JustOnce] is a one-off task, started in the parent's chat when they say yes. */
enum class SuggestKind { JustOnce, Daily, Weekly, Monthly }

data class SuggestDraft(
    val title: String = "",
    val prompt: String = "",
    val kind: SuggestKind = SuggestKind.Monthly,
    val time: LocalTime = LocalTime.of(10, 0),
    val day: DayOfWeek = DayOfWeek.MONDAY,
    val dayOfMonth: Int = 1,
    val sending: Boolean = false,
    val problem: UiText? = null,
) {
    val canSend: Boolean
        get() =
            !sending && title.trim().length in 1..FamilyLimits.MAX_TITLE &&
                prompt.trim().length in FamilyLimits.MIN_PROMPT..FamilyLimits.MAX_PROMPT

    /** The schedule sent with a routine; null for a one-off job. */
    fun schedule(): RoutineSchedule? =
        when (kind) {
            SuggestKind.JustOnce -> null
            SuggestKind.Daily -> RoutineSchedule.Daily(time)
            SuggestKind.Weekly -> RoutineSchedule.Weekly(setOf(day), time)
            SuggestKind.Monthly -> RoutineSchedule.Monthly(dayOfMonth, time)
        }
}

data class ParentDetailUiState(
    val loading: Boolean = true,
    val link: FamilyLink? = null,
    val digest: FamilyDigest? = null,
    val alerts: List<FamilyAlert> = emptyList(),
    val help: List<HelpRequest> = emptyList(),
    val proposals: List<FamilyProposal> = emptyList(),
    val routines: List<Routine> = emptyList(),
    val replyDrafts: Map<String, String> = emptyMap(),
    /** The help request a reply is being sent for. */
    val sendingReply: String? = null,
    /** The help request a voice reply is being recorded for, and for how long. */
    val recordingFor: String? = null,
    val recordSeconds: Int = 0,
    /** Stays until dismissed: what was sent, or why not. */
    val notice: UiText? = null,
    val problem: UiText? = null,
    val suggest: SuggestDraft? = null,
    /** Scopes asked for here, so the button says so. */
    val requested: Set<String> = emptySet(),
    val labelDraft: String? = null,
    val pickingTime: Boolean = false,
    val confirmLeave: Boolean = false,
    val left: Boolean = false,
) {
    val isActive: Boolean get() = link?.state == LinkState.Active

    fun has(scope: String): Boolean = link?.scopes?.contains(scope) == true

    /** Scopes the helper may ask for: off now, and ones the parent can turn on. */
    val askable: List<String>
        get() =
            listOf(
                FamilyScopes.TASK_DETAILS,
                FamilyScopes.INACTIVITY,
                FamilyScopes.DIGEST,
                FamilyScopes.SUGGEST,
            ).filterNot {
                has(it)
            }
}

/** One parent, seen by their helper: today's summary, alerts, help requests, suggestions and what they share. */
@HiltViewModel
class ParentDetailViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val family: FamilyRepository,
        private val events: FamilyEvents,
        private val recorder: VoiceRecorder,
    ) : ViewModel() {
        private val linkId: String = checkNotNull(savedStateHandle["linkId"])
        private val state = MutableStateFlow(ParentDetailUiState())
        val uiState: StateFlow<ParentDetailUiState> = state.asStateFlow()
        private var timer: Job? = null

        init {
            refresh()
            viewModelScope.launch { events.changes.collect { if (it.linkId == null || it.linkId == linkId) refresh() } }
        }

        /** Each part is fetched on its own: a part the parent does not share answers 403/404 and is just left out. */
        fun refresh() {
            viewModelScope.launch {
                when (val r = family.link(linkId)) {
                    is FamilyResult.Success -> {
                        state.update { it.copy(loading = false, link = r.value, problem = null) }
                        if (r.value.state == LinkState.Active) loadParts(r.value)
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(loading = false, problem = r.error.message()) }
                    }
                }
            }
        }

        private fun loadParts(link: FamilyLink) {
            viewModelScope.launch {
                val digest = if (FamilyScopes.DIGEST in link.scopes) family.digestToday(linkId).valueOrNull() else null
                state.update { it.copy(digest = digest) }
            }
            viewModelScope.launch {
                val alerts = family.alerts(linkId).valueOrNull() ?: return@launch
                // Shown as new this time, and marked seen on the server so the dot goes.
                state.update { it.copy(alerts = alerts) }
                alerts.filter { !it.seen }.forEach { family.markSeen(it.id) }
            }
            viewModelScope.launch {
                val help = family.helpForMe(includeClosed = true).valueOrNull() ?: return@launch
                state.update { s ->
                    s.copy(
                        help =
                            help.filter { it.linkId == linkId }.sortedByDescending {
                                it.state ==
                                    HelpState.Open
                            },
                    )
                }
            }
            if (FamilyScopes.SUGGEST in link.scopes) {
                viewModelScope.launch {
                    val proposals = family.proposalsOn(linkId).valueOrNull() ?: return@launch
                    state.update { it.copy(proposals = proposals) }
                }
                viewModelScope.launch {
                    val routines = family.suggestedRoutines(linkId).valueOrNull() ?: return@launch
                    state.update { it.copy(routines = routines) }
                }
            }
        }

        fun onReplyChanged(
            helpId: String,
            text: String,
        ) = state.update { it.copy(replyDrafts = it.replyDrafts + (helpId to text.take(FamilyLimits.MAX_REPLY_TEXT))) }

        fun onSendReply(helpId: String) {
            val words =
                state.value.replyDrafts[helpId]
                    ?.trim()
                    .orEmpty()
            if (words.isEmpty() || state.value.sendingReply != null) return
            state.update { it.copy(sendingReply = helpId, notice = null) }
            viewModelScope.launch {
                when (val r = family.reply(helpId, words)) {
                    is FamilyResult.Success -> {
                        state.update {
                            it.copy(
                                sendingReply = null,
                                replyDrafts = it.replyDrafts - helpId,
                                notice = text(R.string.parent_reply_sent, parentName()),
                            )
                        }
                        refresh()
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(sendingReply = null, notice = r.error.message()) }
                    }
                }
            }
        }

        /** Tap to record a spoken reply, tap again to send it. The recording is not kept anywhere. */
        fun onRecordTap(helpId: String) {
            val s = state.value
            when {
                s.recordingFor == helpId -> stopAndSend(helpId)
                s.recordingFor == null && s.sendingReply == null -> start(helpId)
            }
        }

        private fun start(helpId: String) {
            if (!recorder.start()) {
                state.update { it.copy(notice = text(R.string.parent_mic_unavailable)) }
                return
            }
            state.update { it.copy(recordingFor = helpId, recordSeconds = 0, notice = null) }
            timer =
                viewModelScope.launch {
                    var elapsed = 0L
                    while (true) {
                        delay(TICK_MS)
                        elapsed += TICK_MS
                        if (elapsed >= VoiceRecorder.MAX_MILLIS) {
                            stopAndSend(helpId)
                            return@launch
                        }
                        state.update { it.copy(recordSeconds = (elapsed / TICK_MS).toInt()) }
                    }
                }
        }

        private fun stopAndSend(helpId: String) {
            timer?.cancel()
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                state.update { it.copy(recordingFor = null, notice = text(R.string.parent_too_short)) }
                return
            }
            state.update { it.copy(recordingFor = null, sendingReply = helpId) }
            viewModelScope.launch {
                when (val r = family.replyByVoice(helpId, recording)) {
                    is FamilyResult.Success -> {
                        val heard = r.value.ifBlank { null }
                        state.update {
                            it.copy(
                                sendingReply = null,
                                notice =
                                    heard?.let { words -> text(R.string.parent_voice_sent_words, parentName(), words) }
                                        ?: text(R.string.parent_reply_sent, parentName()),
                            )
                        }
                        refresh()
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(sendingReply = null, notice = r.error.message()) }
                    }
                }
            }
        }

        fun onMicDenied() = state.update { it.copy(notice = text(R.string.parent_mic_denied)) }

        fun onOpenSuggest() = state.update { it.copy(suggest = SuggestDraft()) }

        fun onSuggestChanged(draft: SuggestDraft) =
            state.update {
                it.copy(
                    suggest =
                        draft.copy(
                            title = draft.title.take(FamilyLimits.MAX_TITLE),
                            prompt = draft.prompt.take(FamilyLimits.MAX_PROMPT),
                            problem = null,
                        ),
                )
            }

        fun onCloseSuggest() = state.update { it.copy(suggest = null) }

        fun onSendSuggest() {
            val draft = state.value.suggest ?: return
            if (!draft.canSend) return
            state.update { it.copy(suggest = draft.copy(sending = true, problem = null)) }
            viewModelScope.launch {
                when (val r = family.suggest(linkId, draft.title, draft.prompt, draft.schedule())) {
                    is FamilyResult.Success -> {
                        state.update {
                            it.copy(
                                suggest = null,
                                proposals = listOf(r.value) + it.proposals,
                                notice = text(R.string.parent_suggest_sent, parentName()),
                            )
                        }
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(suggest = draft.copy(sending = false, problem = r.error.message())) }
                    }
                }
            }
        }

        fun onWithdraw(proposalId: String) {
            viewModelScope.launch {
                when (val r = family.withdraw(proposalId)) {
                    is FamilyResult.Success -> {
                        state.update { s ->
                            s.copy(
                                proposals =
                                    s.proposals.map {
                                        if (it.id ==
                                            proposalId
                                        ) {
                                            it.copy(state = ProposalState.Withdrawn)
                                        } else {
                                            it
                                        }
                                    },
                            )
                        }
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(notice = r.error.message()) }
                    }
                }
            }
        }

        /** Pause or resume a routine this helper suggested (the only change a helper can make to it). */
        fun onRoutineEnabled(
            routineId: String,
            enabled: Boolean,
        ) {
            viewModelScope.launch {
                when (val r = family.setSuggestedRoutineEnabled(linkId, routineId, enabled)) {
                    is FamilyResult.Success -> {
                        state.update { s ->
                            s.copy(
                                routines =
                                    s.routines.map {
                                        if (it.id ==
                                            routineId
                                        ) {
                                            r.value
                                        } else {
                                            it
                                        }
                                    },
                            )
                        }
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(notice = r.error.message()) }
                    }
                }
            }
        }

        /** Asks the parent to share more. They may say yes (with their own fingerprint) or ignore it. */
        fun onAskForMore(scope: String) {
            viewModelScope.launch {
                when (val r = family.requestScope(linkId, scope)) {
                    is FamilyResult.Success -> {
                        state.update {
                            it.copy(
                                requested = it.requested + scope,
                                notice = text(R.string.parent_asked_more, parentName()),
                            )
                        }
                    }

                    is FamilyResult.Failure -> {
                        state.update { it.copy(notice = r.error.message()) }
                    }
                }
            }
        }

        fun onEditLabel() = state.update { it.copy(labelDraft = it.link?.label.orEmpty()) }

        fun onLabelChanged(value: String) = state.update { it.copy(labelDraft = value.take(MAX_LABEL)) }

        fun onLabelDismissed() = state.update { it.copy(labelDraft = null) }

        fun onSaveLabel() {
            val draft =
                state.value.labelDraft
                    ?.trim()
                    .orEmpty()
            if (draft.isEmpty()) return
            viewModelScope.launch {
                when (val r = family.setLabel(linkId, draft)) {
                    is FamilyResult.Success -> state.update { it.copy(link = r.value, labelDraft = null) }
                    is FamilyResult.Failure -> state.update { it.copy(labelDraft = null, notice = r.error.message()) }
                }
            }
        }

        fun onPickTime() = state.update { it.copy(pickingTime = true) }

        fun onTimeDismissed() = state.update { it.copy(pickingTime = false) }

        fun onDigestTime(time: LocalTime) {
            state.update { it.copy(pickingTime = false) }
            viewModelScope.launch {
                when (val r = family.setDigestTime(linkId, time)) {
                    is FamilyResult.Success -> state.update { it.copy(link = r.value) }
                    is FamilyResult.Failure -> state.update { it.copy(notice = r.error.message()) }
                }
            }
        }

        fun onLeave() = state.update { it.copy(confirmLeave = true) }

        fun onLeaveDismissed() = state.update { it.copy(confirmLeave = false) }

        fun onLeaveConfirmed() {
            state.update { it.copy(confirmLeave = false) }
            viewModelScope.launch {
                when (val r = family.end(linkId)) {
                    is FamilyResult.Success -> state.update { it.copy(left = true) }
                    is FamilyResult.Failure -> state.update { it.copy(notice = r.error.message()) }
                }
            }
        }

        fun onNoticeDismissed() = state.update { it.copy(notice = null) }

        override fun onCleared() = recorder.cancel()

        private fun parentName(): String =
            state.value.link
                ?.label
                ?.ifBlank { null } ?: state.value.link
                ?.other
                ?.name
                .orEmpty()

        private fun <T> FamilyResult<T>.valueOrNull(): T? = (this as? FamilyResult.Success)?.value

        private companion object {
            const val TICK_MS = 1_000L
            const val MAX_LABEL = 40
        }
    }
