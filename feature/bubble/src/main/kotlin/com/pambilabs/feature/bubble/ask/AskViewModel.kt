package com.pambilabs.feature.bubble.ask

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.screen.AnswerAudio
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenAnswer
import com.pambilabs.core.data.screen.ScreenError
import com.pambilabs.core.data.screen.ScreenHelpRepository
import com.pambilabs.core.data.screen.ScreenQuestion
import com.pambilabs.core.data.screen.ScreenResult
import com.pambilabs.core.data.screen.SpokenQuestion
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.CaptureOutcome
import com.pambilabs.feature.bubble.GuideRequest
import com.pambilabs.feature.bubble.backendCode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Where the panel is in answering one question. */
enum class AskPhase {
    /** Taking the picture; the panel draws nothing, so it is not in the picture. */
    Capturing,

    /** The app on screen hides itself (FLAG_SECURE). Nothing was sent. */
    Secure,

    /** The picture could not be taken. */
    CaptureFailed,

    /** Ready for a question: mic and quick actions. */
    Ready,

    Listening,

    /** The question is with Pambi. */
    Thinking,

    Answer,

    Error,

    /** "Do this for me": the user checks and edits the request before it goes to the agent. */
    Handoff,
}

/** Why the last question did not work. */
enum class AskProblem {
    Network,
    NotHeard,
    TooLarge,
    RateLimited,
    ConsentNeeded,
    SignedOut,
    Unavailable,
    MicUnavailable,
    Unknown,
}

data class AskUiState(
    val phase: AskPhase = AskPhase.Capturing,
    /** The question being answered, for the "Looking at your screen…" line. */
    val action: ScreenAction? = null,
    /** What Pambi heard, shown as "You asked: …". */
    val heard: String? = null,
    val answer: ScreenAnswer? = null,
    /** True while the spoken answer plays. */
    val speaking: Boolean = false,
    val canReplay: Boolean = false,
    val problem: AskProblem? = null,
    val goalDraft: String = "",
    val sendingGoal: Boolean = false,
    /** True once the user typed instead of speaking. */
    val typing: Boolean = false,
    val typedQuestion: String = "",
)

/** One-off things the panel's activity does. */
sealed interface AskEffect {
    /** Close the panel and show the steps over the user's app. */
    data class ShowGuide(
        val request: GuideRequest,
    ) : AskEffect

    /** Open the app on this chat. */
    data class OpenChat(
        val chatId: String,
    ) : AskEffect

    data object Close : AskEffect
}

@HiltViewModel
class AskViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val screens: ScreenHelpRepository,
        private val recorder: VoiceRecorder,
        private val player: AudioPlayer,
        private val chats: ChatRepository,
        private val bus: BubbleBus,
        private val locale: LocaleManager,
    ) : ViewModel() {
        internal var clock: () -> Long = System::currentTimeMillis

        /** Set when the panel opened from "Look again" or "Next" on the guide: ask for the next step at once. */
        private val followUp: Boolean = savedState.get<Boolean>(EXTRA_FOLLOW_UP) == true

        private val _state = MutableStateFlow(AskUiState())
        val state: StateFlow<AskUiState> = _state.asStateFlow()

        private val effects = Channel<AskEffect>(Channel.BUFFERED)
        val effect: Flow<AskEffect> = effects.receiveAsFlow()

        private var picture: CaptureOutcome.Picture? = null
        private var sessionId: String? = null
        private var audio: AnswerAudio? = null
        private var lastQuestion: ScreenQuestion? = null
        private var lastKey: String = ""
        private var asking: Job? = null
        private var listenTimeout: Job? = null
        private var handingOver = false

        private val language: String? get() = locale.currentLanguage()?.backendCode()

        /** The capture finished. [micAllowed]: the microphone may be used now, so listening starts at once. */
        fun onCapture(
            outcome: CaptureOutcome,
            micAllowed: Boolean,
        ) {
            if (_state.value.phase != AskPhase.Capturing) return
            when (outcome) {
                is CaptureOutcome.Picture -> {
                    picture = outcome
                    sessionId = bus.liveSession(clock())
                    _state.update { it.copy(phase = AskPhase.Ready) }
                    when {
                        followUp && sessionId != null -> ask(ScreenAction.Next)
                        micAllowed -> startListening()
                    }
                }

                CaptureOutcome.Secure -> {
                    _state.update { it.copy(phase = AskPhase.Secure) }
                }

                CaptureOutcome.Failed -> {
                    _state.update { it.copy(phase = AskPhase.CaptureFailed) }
                }
            }
        }

        // --- the question ---

        /** The mic button: start listening, or stop and send what was said. */
        fun onMicTapped() {
            if (_state.value.phase == AskPhase.Listening) stopListening() else startListening()
        }

        /** Call only once the microphone permission is granted. */
        fun startListening() {
            val phase = _state.value.phase
            if (phase == AskPhase.Thinking || picture == null || phase == AskPhase.Handoff) return
            player.stop()
            if (!recorder.start()) {
                _state.update { it.copy(phase = AskPhase.Error, problem = AskProblem.MicUnavailable) }
                return
            }
            _state.update { it.copy(phase = AskPhase.Listening, speaking = false, problem = null, typing = false) }
            listenTimeout?.cancel()
            listenTimeout =
                viewModelScope.launch {
                    delay(VoiceRecorder.MAX_MILLIS)
                    if (_state.value.phase == AskPhase.Listening) stopListening()
                }
        }

        private fun stopListening() {
            listenTimeout?.cancel()
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                _state.update { it.copy(phase = AskPhase.Error, problem = AskProblem.NotHeard) }
                return
            }
            ask(ScreenAction.Ask, audio = SpokenQuestion(recording.bytes, recording.mimeType))
        }

        /** The microphone was refused: the user can still type or use a quick action. */
        fun onMicRefused() {
            _state.update {
                it.copy(
                    typing = true,
                    phase =
                        if (it.phase ==
                            AskPhase.Listening
                        ) {
                            AskPhase.Ready
                        } else {
                            it.phase
                        },
                )
            }
        }

        fun onTypeInstead() {
            if (_state.value.phase == AskPhase.Listening) recorder.cancel()
            listenTimeout?.cancel()
            _state.update {
                it.copy(typing = true, phase = if (it.phase == AskPhase.Listening) AskPhase.Ready else it.phase)
            }
        }

        fun onTypedChanged(text: String) = _state.update { it.copy(typedQuestion = text.take(MAX_TYPED)) }

        fun onTypedSent() {
            val text = _state.value.typedQuestion.trim()
            if (text.isEmpty()) return
            ask(ScreenAction.Ask, text = text)
        }

        /** A quick action: Explain, Translate or Is this a scam? */
        fun onQuickAction(action: ScreenAction) {
            if (action == ScreenAction.Ask) {
                startListening()
                return
            }
            if (_state.value.phase == AskPhase.Listening) recorder.cancel()
            listenTimeout?.cancel()
            ask(action)
        }

        fun onRetry() {
            val q = lastQuestion ?: return
            send(q, lastKey)
        }

        private fun ask(
            action: ScreenAction,
            text: String? = null,
            audio: SpokenQuestion? = null,
        ) {
            val pic = picture ?: return
            val lang = language
            val question =
                ScreenQuestion(
                    action = action,
                    picture = pic.picture,
                    sessionId = sessionId,
                    text = text,
                    audio = audio,
                    language = lang,
                    targetLanguage = if (action == ScreenAction.Translate) lang else null,
                )
            // The same key on a retry, so the server answers once even if the first try got through.
            lastQuestion = question
            lastKey = UUID.randomUUID().toString()
            send(question, lastKey)
        }

        private fun send(
            question: ScreenQuestion,
            key: String,
        ) {
            if (asking?.isActive == true) return
            player.stop()
            _state.update {
                it.copy(
                    phase = AskPhase.Thinking,
                    action = question.action,
                    problem = null,
                    heard = question.text ?: it.heard.takeIf { question.audio == null },
                    speaking = false,
                )
            }
            asking =
                viewModelScope.launch {
                    when (val r = screens.ask(key, question)) {
                        is ScreenResult.Success -> answered(r.value)
                        is ScreenResult.Failure -> failed(r.error, question)
                    }
                }
        }

        private fun answered(answer: ScreenAnswer) {
            sessionId = answer.sessionId.ifBlank { null }
            sessionId?.let { bus.rememberSession(it, clock()) }
            audio = null
            _state.update {
                it.copy(
                    phase = AskPhase.Answer,
                    answer = answer,
                    heard = answer.heard ?: it.heard,
                    typedQuestion = "",
                    canReplay = answer.audio != null,
                )
            }
            speak()
        }

        private fun failed(
            error: ScreenError,
            question: ScreenQuestion,
        ) {
            // The earlier conversation has gone: ask again as a new one, with the same picture.
            if (error == ScreenError.SessionGone && question.sessionId != null) {
                sessionId = null
                bus.forgetSession()
                val fresh =
                    question.copy(
                        sessionId = null,
                        action =
                            if (question.action ==
                                ScreenAction.Next
                            ) {
                                ScreenAction.Explain
                            } else {
                                question.action
                            },
                    )
                lastQuestion = fresh
                lastKey = UUID.randomUUID().toString()
                asking = null
                send(fresh, lastKey)
                return
            }
            _state.update { it.copy(phase = AskPhase.Error, problem = problemOf(error)) }
        }

        // --- speaking ---

        fun onReplay() = speak()

        fun onStopSpeaking() {
            player.stop()
            _state.update { it.copy(speaking = false) }
        }

        private fun speak() {
            val ref = _state.value.answer?.audio ?: return
            viewModelScope.launch {
                val clip =
                    audio ?: when (val r = screens.audio(ref)) {
                        is ScreenResult.Success -> r.value.also { audio = it }
                        is ScreenResult.Failure -> null
                    }
                if (clip == null) {
                    _state.update { it.copy(canReplay = false, speaking = false) }
                    return@launch
                }
                _state.update { it.copy(speaking = true) }
                try {
                    player.play(clip.bytes, clip.mimeType)
                } finally {
                    _state.update { it.copy(speaking = false) }
                }
            }
        }

        // --- show me where ---

        /** Close the panel and mark the first step on the user's own screen. */
        fun onShowMe() {
            val answer = _state.value.answer ?: return
            val pic = picture ?: return
            if (answer.steps.isEmpty()) return
            player.stop()
            effects.trySend(
                AskEffect.ShowGuide(
                    GuideRequest(
                        sessionId = answer.sessionId,
                        steps = answer.steps,
                        index = 0,
                        captured = pic.picture.screen,
                        capturedAtMillis = pic.capturedAtMillis,
                        moreSteps = answer.moreSteps,
                        language = answer.language,
                    ),
                ),
            )
            // The picture is no longer needed once the guide has what it draws from.
            picture = null
        }

        // --- do this for me ---

        fun onDoThisForMe() {
            if (_state.value.phase == AskPhase.Listening) recorder.cancel()
            player.stop()
            val s = _state.value
            val goal = s.answer?.suggestedGoal ?: s.heard ?: s.typedQuestion
            _state.update { it.copy(phase = AskPhase.Handoff, goalDraft = goal.trim(), speaking = false) }
        }

        fun onGoalChanged(text: String) = _state.update { it.copy(goalDraft = text.take(MAX_GOAL)) }

        fun onGoalBack() = _state.update { it.copy(phase = if (it.answer != null) AskPhase.Answer else AskPhase.Ready) }

        /**
         * The user's own tap on "Start": only the words they checked go to the agent, as a new chat. The picture
         * is never passed on. From there every task rule applies (Pambi stops before any final step).
         */
        fun onGoalConfirmed() {
            val goal = _state.value.goalDraft.trim()
            if (goal.length < MIN_GOAL || handingOver) return
            handingOver = true
            _state.update { it.copy(sendingGoal = true) }
            viewModelScope.launch {
                val chatId = UUID.randomUUID().toString()
                chats.send(chatId, goal)
                endSession()
                effects.send(AskEffect.OpenChat(chatId))
            }
        }

        // --- closing ---

        /** Close or Stop: nothing more is asked about this screen, and the server forgets the conversation. */
        fun onClose() {
            player.stop()
            if (_state.value.phase == AskPhase.Listening) recorder.cancel()
            viewModelScope.launch {
                endSession()
                effects.send(AskEffect.Close)
            }
        }

        private suspend fun endSession() {
            val id = sessionId ?: return
            sessionId = null
            bus.forgetSession()
            screens.endSession(id)
        }

        override fun onCleared() {
            recorder.cancel()
            player.stop()
            picture = null
            audio = null
        }

        companion object {
            const val EXTRA_FOLLOW_UP = "follow_up"
            const val MAX_TYPED = 1000
            const val MAX_GOAL = 500
            const val MIN_GOAL = 3

            fun problemOf(error: ScreenError): AskProblem =
                when (error) {
                    ScreenError.Network -> AskProblem.Network
                    ScreenError.NotHeard -> AskProblem.NotHeard
                    ScreenError.TooLarge -> AskProblem.TooLarge
                    ScreenError.RateLimited -> AskProblem.RateLimited
                    ScreenError.ConsentNeeded -> AskProblem.ConsentNeeded
                    ScreenError.SignedOut -> AskProblem.SignedOut
                    ScreenError.Unavailable -> AskProblem.Unavailable
                    ScreenError.SessionGone, ScreenError.Unknown -> AskProblem.Unknown
                }
        }
    }
