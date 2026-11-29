package com.pambilabs.feature.chat

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.DEFAULT_CHAT
import com.pambilabs.core.data.chat.GovPortal
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.location.LocationExplained
import com.pambilabs.core.data.review.LiveViewResult
import com.pambilabs.core.data.review.SecureLink
import com.pambilabs.core.data.review.SecurePages
import com.pambilabs.core.data.routines.RoutineLimits
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutinesRepository
import com.pambilabs.core.data.routines.RoutinesResult
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.core.emergency.EmergencyCheck
import com.pambilabs.feature.chat.activity.ActivityPhase
import com.pambilabs.feature.chat.activity.ChatItem
import com.pambilabs.feature.chat.activity.StatusCheck
import com.pambilabs.feature.chat.activity.TaskActivity
import com.pambilabs.feature.chat.activity.Toggle
import com.pambilabs.feature.chat.activity.buildChatItems
import com.pambilabs.feature.chat.activity.isAwaitingReply
import com.pambilabs.feature.chat.activity.tasksToRefresh
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
import javax.inject.Inject

/** What the microphone is doing. */
sealed interface VoiceState {
    data object Idle : VoiceState

    data class Recording(
        val seconds: Int,
    ) : VoiceState

    /** The recording is on its way to the backend. */
    data object Sending : VoiceState
}

/**
 * A short line above the composer. Most are about voice; [StopFailed] is a Stop that did not reach the backend,
 * [LiveUnavailable] a Watch live the backend could not give, [SecurePageBlocked] a secure link the app won't open.
 */
enum class VoiceNotice {
    TooShort,
    NoConnection,
    Failed,
    MicUnavailable,
    PermissionDenied,
    StopFailed,
    LiveUnavailable,
    SecurePageBlocked,
}

/** The secure page open full screen: a take-over link from a message, or a task's live view ([live]). */
@Immutable
data class OpenSecurePage(
    val link: SecureLink,
    val live: Boolean,
)

@Immutable
data class ChatUiState(
    /** Oldest first. */
    val messages: List<ChatMessage> = emptyList(),
    /** The conversation as the list shows it: messages, each task's activity, times and the typing row. */
    val items: List<ChatItem> = emptyList(),
    val input: String = "",
    val voice: VoiceState = VoiceState.Idle,
    val notice: VoiceNotice? = null,
    /** False until the user has been told why Pambi wants the location. Starts true so nothing flashes up early. */
    val locationExplained: Boolean = true,
    /** Weekly status checks the user asked for from a receipt card, by acknowledgement number. */
    val statusChecks: Map<String, StatusCheck> = emptyMap(),
    /** The secure page shown in the app's own browser; in memory only (its link carries a token). */
    val securePage: OpenSecurePage? = null,
    /** The task whose live view is being asked for, so its button shows it is busy. */
    val liveOpening: String? = null,
) {
    /** The user has had the last word and Pambi has not answered yet: show that it is working on it. */
    val isThinking: Boolean get() = messages.isAwaitingReply()

    /** A task Pambi is working on right now, if any: the screen keeps its clock and its pill going. */
    val working: TaskActivity? get() =
        items.firstNotNullOfOrNull { (it as? ChatItem.Activity)?.activity?.takeIf { a -> !a.phase.isOver } }

    val canSend: Boolean get() = input.isNotBlank()
}

@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val chat: ChatRepository,
        private val recorder: VoiceRecorder,
        private val location: LocationExplained,
        private val emergency: EmergencyCheck,
        private val routines: RoutinesRepository,
        private val securePages: SecurePages,
    ) : ViewModel() {
        /** Which chat this screen is: part of the route, so it survives the process being recreated. */
        private val chatId: String = savedStateHandle.get<String>("chatId") ?: DEFAULT_CHAT
        private val input = MutableStateFlow(savedStateHandle.get<String>("initialPrompt").orEmpty())
        private val voice = MutableStateFlow<VoiceState>(VoiceState.Idle)
        private val notice = MutableStateFlow<VoiceNotice?>(null)
        private var timer: Job? = null
        private val explained = MutableStateFlow(true)
        private val toggles = MutableStateFlow<Map<String, Toggle>>(emptyMap())
        private val checks = MutableStateFlow<Map<String, StatusCheck>>(emptyMap())
        private val securePage = MutableStateFlow<OpenSecurePage?>(null)
        private val liveOpening = MutableStateFlow<String?>(null)

        init {
            viewModelScope.launch { explained.value = location.isExplained() }
            // Only this chat's replies are spoken while it is on screen.
            chat.setActiveChat(chatId)
            viewModelScope.launch {
                // Again whenever a new task appears in the chat.
                chat
                    .messages(chatId)
                    .map { messages -> messages.mapNotNull { it.taskRef }.distinct() }
                    .distinctUntilChanged()
                    .collectLatest { catchUp() }
            }
        }

        private val conversation =
            combine(chat.messages(chatId), chat.activity(chatId), toggles) { messages, steps, open ->
                messages to buildChatItems(messages, steps, open)
            }

        private val extras =
            combine(explained, checks, securePage, liveOpening) { known, set, page, opening ->
                Extras(known, set, page, opening)
            }

        val uiState: StateFlow<ChatUiState> =
            combine(
                conversation,
                input,
                voice,
                notice,
                extras,
            ) { (messages, items), text, voiceState, voiceNotice, more ->
                ChatUiState(
                    messages = messages,
                    items = items,
                    input = text,
                    voice = voiceState,
                    notice = voiceNotice,
                    locationExplained = more.explained,
                    statusChecks = more.checks,
                    securePage = more.page,
                    liveOpening = more.opening,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ChatUiState())

        /**
         * Brings the activity of the chat's recent tasks up to date: steps missed while the app was closed, and,
         * while a task is still going, its new steps every few seconds (a backend that runs tasks in another
         * process sends no steps on the stream, only on request). Stops once nothing is going.
         */
        private suspend fun catchUp() {
            val asked = mutableSetOf<String>()
            while (true) {
                val messages = chat.messages(chatId).first()
                val steps = chat.activity(chatId).first()
                val due = tasksToRefresh(messages, steps)
                // A task with no steps at all is asked about once: an old backend has none to give.
                val fetch = due.filter { task -> steps.any { it.taskId == task } || asked.add(task) }
                if (fetch.isEmpty()) return
                fetch.forEach { chat.refreshActivity(it) }
                delay(POLL_MS)
            }
        }

        /** The user opened or shut a task's steps. Holds until the task moves on (it shuts itself when done). */
        fun onToggleActivity(
            taskId: String,
            phase: ActivityPhase,
            expanded: Boolean,
        ) {
            toggles.update { it + (taskId to Toggle(phase, !expanded)) }
        }

        fun onInputChanged(text: String) {
            notice.value = null
            input.update { text }
        }

        /**
         * Checks what the user is about to send for emergency words, on the phone, before anything else (even the
         * location question): the emergency card shows at once, with no network. The message is still sent.
         */
        fun onSendRequested() {
            emergency.check(input.value)
        }

        fun onSend() {
            val text = input.value
            if (text.isBlank()) return
            chat.stopSpeaking()
            // Clear at once so the field is ready for the next message; the outbox now owns delivery.
            input.update { "" }
            send(text)
        }

        /** The user tapped Stop on a running task. The task's own steps then show it as stopped. */
        fun onStopTask(taskId: String) {
            notice.value = null
            viewModelScope.launch {
                if (chat.stopTask(taskId) != SendResult.Delivered) notice.value = VoiceNotice.StopFailed
            }
        }

        /**
         * The user's own tap on a receipt card: a routine that opens the portal's status page every Monday morning
         * and tells them what it says. Status pages need a security code, so each run stops for the user's take-over;
         * the routine never gets around it. Nothing is created without this tap.
         */
        fun onWeeklyCheck(receipt: GovReceipt) {
            val ref = receipt.reference
            if (checks.value[ref] == StatusCheck.Saving || checks.value[ref] == StatusCheck.Set) return
            checks.update { it + (ref to StatusCheck.Saving) }
            viewModelScope.launch {
                val r =
                    routines.create(
                        idempotencyKey = "status-check-$ref",
                        title = statusTitle(receipt).take(RoutineLimits.MAX_TITLE),
                        prompt = statusPrompt(receipt),
                        schedule = RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), LocalTime.of(STATUS_HOUR, 0)),
                        enabled = true,
                    )
                val state = if (r is RoutinesResult.Success) StatusCheck.Set else StatusCheck.Failed
                checks.update { it + (ref to state) }
            }
        }

        /** A take-over link from Pambi: opens in the app's own browser, never in another app. */
        fun onOpenSecurePage(url: String) {
            val link = securePages.link(url)
            if (link == null) {
                notice.value = VoiceNotice.SecurePageBlocked
                return
            }
            notice.value = null
            securePage.value = OpenSecurePage(link, live = false)
        }

        /**
         * The user's tap on Watch live while a task runs: asks the backend for a fresh, single-use link and opens it
         * in the app's own browser, view only (the page refuses input unless the task waits for a take-over).
         */
        fun onWatchLive(taskId: String) {
            if (liveOpening.value != null) return
            notice.value = null
            liveOpening.value = taskId
            viewModelScope.launch {
                when (val r = securePages.live(taskId)) {
                    is LiveViewResult.Ready -> securePage.value = OpenSecurePage(r.link, live = true)
                    LiveViewResult.Offline -> notice.value = VoiceNotice.NoConnection
                    LiveViewResult.Unavailable -> notice.value = VoiceNotice.LiveUnavailable
                }
                liveOpening.value = null
            }
        }

        /** The secure page was closed; its link is dropped (it was single-use). */
        fun onSecurePageClosed() {
            securePage.value = null
        }

        fun onRetry(messageId: String) {
            viewModelScope.launch { chat.retry(messageId) }
        }

        /** The microphone was tapped and the permission is granted: start listening. */
        fun onMicTapped() {
            if (voice.value != VoiceState.Idle) return
            chat.stopSpeaking() // the user's turn: Pambi stops talking
            notice.value = null
            if (!recorder.start()) {
                notice.value = VoiceNotice.MicUnavailable
                return
            }
            voice.value = VoiceState.Recording(0)
            timer =
                viewModelScope.launch {
                    var elapsed = 0L
                    while (true) {
                        delay(TICK_MS)
                        elapsed += TICK_MS
                        if (elapsed >= VoiceRecorder.MAX_MILLIS) {
                            // The speech service takes 30 seconds at most, so send what there is.
                            onStopRecording()
                            return@launch
                        }
                        voice.value = VoiceState.Recording((elapsed / TICK_MS).toInt())
                    }
                }
        }

        /** The user has been told why the location is wanted; whatever they answered, do not ask again. */
        fun onLocationExplained() {
            explained.value = true
            viewModelScope.launch { location.markExplained() }
        }

        fun onPermissionDenied() {
            notice.value = VoiceNotice.PermissionDenied
        }

        /** Stop listening and send what was said. */
        fun onStopRecording() {
            if (voice.value !is VoiceState.Recording) return
            timer?.cancel()
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                voice.value = VoiceState.Idle
                notice.value = VoiceNotice.TooShort
                return
            }
            voice.value = VoiceState.Sending
            viewModelScope.launch {
                notice.value =
                    when (chat.sendVoice(chatId, recording)) {
                        SendResult.Delivered -> null
                        SendResult.Retryable -> VoiceNotice.NoConnection
                        SendResult.Rejected -> VoiceNotice.Failed
                    }
                voice.value = VoiceState.Idle
            }
        }

        fun onCancelRecording() {
            timer?.cancel()
            recorder.cancel()
            voice.value = VoiceState.Idle
        }

        override fun onCleared() {
            recorder.cancel()
            chat.setActiveChat(null)
        }

        /** A one-tap answer, such as "I've paid" after paying in the merchant's app. */
        fun onQuickReply(text: String) {
            chat.stopSpeaking()
            send(text)
        }

        private fun send(text: String) {
            viewModelScope.launch { chat.send(chatId, text) }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val TICK_MS = 1_000L
            const val POLL_MS = 4_000L
        }
    }

private const val STATUS_HOUR = 10

/** The smaller pieces of the screen's state, combined once. */
private data class Extras(
    val explained: Boolean,
    val checks: Map<String, StatusCheck>,
    val page: OpenSecurePage?,
    val opening: String?,
)

/** The routine's name in the list: the number is what the user recognises. */
internal fun statusTitle(receipt: GovReceipt): String =
    when (receipt.portal) {
        GovPortal.Nch -> "Consumer complaint ${receipt.reference}"
        else -> "Grievance ${receipt.reference}"
    }

/** What the routine asks Pambi each week. The number was checked on the portal; the page is the portal's own. */
internal fun statusPrompt(receipt: GovReceipt): String {
    val where = receipt.statusUrl ?: ""
    return "Check the status of my complaint ${receipt.reference} on $where and tell me what it says. " +
        "I will type the security code myself. Do not submit, send or change anything."
}
