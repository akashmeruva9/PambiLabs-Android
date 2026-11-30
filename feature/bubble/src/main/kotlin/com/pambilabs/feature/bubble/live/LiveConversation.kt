package com.pambilabs.feature.bubble.live

import com.pambilabs.core.data.screen.AnswerAudio
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.screen.GuideStep
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenAnswer
import com.pambilabs.core.data.screen.ScreenError
import com.pambilabs.core.data.screen.ScreenHelpRepository
import com.pambilabs.core.data.screen.ScreenQuestion
import com.pambilabs.core.data.screen.ScreenResult
import com.pambilabs.core.data.screen.SpokenAnswerRef
import com.pambilabs.core.data.screen.SpokenQuestion
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.BubbleSystem
import com.pambilabs.feature.bubble.CaptureOutcome
import com.pambilabs.feature.bubble.GuideRequest
import com.pambilabs.feature.bubble.backendCode
import com.pambilabs.feature.bubble.capture.GuideFreshness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What to do as soon as the share starts. */
enum class LiveStart {
    /** Start listening (a tap on the bubble). */
    Listen,

    /** Look at the screen again for the next step (the guide's "Look again"). */
    LookAgain,

    /** Ask at once whether the screen is a scam (the bubble's "Is this a scam?" option). */
    ScamCheck,
}

/** Where the live card is in one turn of the conversation. */
enum class LivePhase {
    /** Waiting: "Tap the bubble to talk". */
    Ready,

    Listening,

    /** A fresh picture and the question are with Pambi. */
    Looking,

    Answer,

    Problem,
}

/** Why the last turn did not work. */
enum class LiveProblem {
    Network,
    NotHeard,
    TooLarge,
    RateLimited,
    ConsentNeeded,
    SignedOut,
    Unavailable,

    /** The microphone is busy (another app has it). */
    MicBusy,

    /** The microphone permission was refused: the buttons still work. */
    MicOff,

    /** The app on screen hides itself (FLAG_SECURE). Nothing was sent. */
    Secure,

    /** No picture could be taken. */
    CaptureFailed,
    Unknown,
}

/** One turn of this share's conversation, for "Conversation" in the bubble's menu (shown only when asked). */
data class LiveTurn(
    /** What the user said, as the server heard it; null for a menu action ([action]). */
    val heard: String?,
    val action: ScreenAction,
    /** Pambi's answer, as words. */
    val answer: String,
)

data class LiveUiState(
    val phase: LivePhase = LivePhase.Ready,
    /** What the turn is about, for "Looking at your screen…" / "Checking for signs of a scam…". */
    val action: ScreenAction? = null,
    /** The microphone's loudness, 0..1, for the listening bars. */
    val level: Float = 0f,
    /** True while listening for a follow-up right after an answer (the answer stays on the card). */
    val followUp: Boolean = false,
    val answer: ScreenAnswer? = null,
    val speaking: Boolean = false,
    val canReplay: Boolean = false,
    val problem: LiveProblem? = null,
    /** True while the card is open beside the bubble; false when tucked away (the share goes on). */
    val open: Boolean = true,
    /** The answer shows in full (it shows three lines until tapped). */
    val expanded: Boolean = false,
    /**
     * The user asked for the answers as words too, for this share only. Pambi speaks them; words are off by default
     * and come back off with every new share, so a tap long ago never leaves text on screen.
     */
    val showWords: Boolean = false,
    /**
     * The answer or problem could not be said at all: neither Pambi's voice nor the phone's own voice could say it.
     * Only then do its words show (as well as with [showWords] or TalkBack).
     */
    val voiceFailed: Boolean = false,
    /** This share's turns, oldest first. Shown only when the user opens "Conversation". */
    val turns: List<LiveTurn> = emptyList(),
    /** For a few seconds after an answer, its one next thing (Show me, Open WhatsApp, Call 1930) shows by the bubble. */
    val chip: Boolean = false,
)

/**
 * The conversation with Pambi while the screen is shared. Every question takes a **fresh** picture of the screen,
 * so Pambi always sees what is there now, and the session id carries the earlier turns, so "and then?" works.
 *
 * Hands-free: listening ends by itself when the user stops speaking, and after Pambi has spoken its answer it
 * listens once more for a follow-up. Pambi never acts: it explains and points, and "Do this for me" only types the
 * request into a new chat for the user to send (rules §1A).
 *
 * All calls come on the main thread; the work runs there too (network and audio suspend, they do not block).
 */
@Singleton
class LiveConversation
    @Inject
    constructor(
        private val screens: ScreenHelpRepository,
        private val recorder: VoiceRecorder,
        private val player: AudioPlayer,
        private val bus: BubbleBus,
        private val locale: LocaleManager,
        private val system: BubbleSystem,
        private val prefs: BubblePrefs,
        private val voice: PhoneVoice,
    ) {
        internal var clock: () -> Long = System::currentTimeMillis
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private val _state = MutableStateFlow(LiveUiState())
        val state: StateFlow<LiveUiState> = _state.asStateFlow()

        private var picture: CaptureOutcome.Picture? = null

        /** The answer's spoken pieces, fetched as soon as the answer comes, played one after another. */
        private var clips: List<Deferred<AnswerAudio?>> = emptyList()

        /** Each guide step's line, by audio id, fetched as the guide starts. */
        private val stepClips = HashMap<String, Deferred<AnswerAudio?>>()
        private var showWords = false
        private var lastQuestion: ScreenQuestion? = null
        private var lastKey = ""
        private var asking: Job? = null
        private var listening: Job? = null
        private var speakingJob: Job? = null

        /** The question being asked was heard while listening for a follow-up. */
        private var heardFollowUp = false

        /** The conversation's last language, else the one picked inside Pambi (the phone's voice falls back further). */
        private val language: String?
            get() = SpeechLanguage.pick(bus.lastLanguage, locale.currentLanguage()?.backendCode())

        init {
            // "Show words" used to be kept on the phone, so one tap long ago left text on screen for good. It is now
            // for one share only: clear what an older version kept.
            scope.launch { if (prefs.showWords.first()) prefs.setShowWords(false) }
        }

        /** "Show words" / "Voice only" in the bubble's menu. For this share only. */
        fun onToggleWords() {
            val on = !showWords
            showWords = on
            _state.update { it.copy(showWords = on) }
        }

        /**
         * The user is about to ask (they started speaking, or touched the screen while the guide waits): the server
         * opens its connections now, which saves about a second on the answer. Sends nothing about the user.
         */
        fun warm() {
            scope.launch { screens.warm() }
        }

        /**
         * Says one guide step in Pambi's voice and the session's language (the server made it with the answer).
         * [fallback] is the phone's own voice, used only when that audio cannot be had.
         */
        fun speakStep(
            step: GuideStep,
            fallback: () -> Unit,
        ) {
            speakingJob?.cancel()
            player.stop()
            val ref = step.audio
            if (ref == null) {
                fallback()
                return
            }
            speakingJob =
                scope.launch {
                    val clip = stepClip(ref).await()
                    if (clip == null) fallback() else player.play(clip.bytes, clip.mimeType)
                }
        }

        /** Stops a step being said (the guide closed or moved on). */
        fun stopStep() {
            speakingJob?.cancel()
            player.stop()
        }

        private fun stepClip(ref: SpokenAnswerRef): Deferred<AnswerAudio?> = stepClips.getOrPut(ref.id) { fetch(ref) }

        private fun fetch(ref: SpokenAnswerRef): Deferred<AnswerAudio?> =
            scope.async {
                when (val r = screens.audio(ref)) {
                    is ScreenResult.Success -> r.value
                    is ScreenResult.Failure -> null
                }
            }

        /** The share has started. */
        fun begin(then: LiveStart) {
            reset()
            when (then) {
                LiveStart.Listen -> listen(followUp = false)
                LiveStart.LookAgain -> ask(ScreenAction.Next, guideAfter = true)
                LiveStart.ScamCheck -> ask(ScreenAction.ScamCheck)
            }
        }

        /** A tap on the bubble while sharing: open the card and listen, or send what was said. */
        fun onBubbleTap() {
            _state.update { it.copy(open = true) }
            when (_state.value.phase) {
                LivePhase.Listening -> finishListening()
                LivePhase.Looking -> Unit
                else -> listen(followUp = false)
            }
        }

        /** Explain, Translate or Is this a scam? on the current screen. */
        fun onQuick(action: ScreenAction) {
            cancelListening()
            ask(action)
        }

        fun onRetry() {
            val q = lastQuestion
            // Not heard: sending the same recording again would not help; listen again instead.
            if (q == null || _state.value.problem == LiveProblem.NotHeard) {
                listen(followUp = false)
                return
            }
            run(q, lastKey, guideAfter = false)
        }

        fun onReplay() {
            cancelListening()
            speak(listenAfter = false)
        }

        fun onStopSpeaking() {
            speakingJob?.cancel()
            player.stop()
            voice.stop()
            _state.update { it.copy(speaking = false) }
        }

        /**
         * The Stop button beside the bubble: Pambi stops whatever it is doing with its voice. Listening ends and
         * nothing is sent; speaking stops and Pambi does not listen again by itself; a question being looked at is
         * dropped. The share goes on: a tap on the bubble asks again.
         */
        fun onStopVoice() {
            when (_state.value.phase) {
                LivePhase.Listening -> {
                    cancelListening()
                }

                LivePhase.Looking -> {
                    asking?.cancel()
                    asking = null
                    quiet()
                }

                else -> {
                    onStopSpeaking()
                    // Stop means "that's enough": the scam verdict's buttons go too (they stay under More).
                    hideChip()
                }
            }
        }

        fun onToggleExpanded() = _state.update { it.copy(expanded = !it.expanded) }

        /** Tucks the card away; the share and the conversation go on. A tap on the bubble opens it again. */
        fun onTuckAway() {
            cancelListening()
            onStopSpeaking()
            hideChip()
            _state.update { it.copy(open = false) }
        }

        /** "Show me": the card steps aside and the steps are marked on the user's own screen. */
        fun onShowMe() {
            val answer = _state.value.answer ?: return
            val pic = picture ?: return
            if (answer.steps.isEmpty()) return
            cancelListening()
            onStopSpeaking()
            if (clock() - pic.capturedAtMillis > GuideFreshness.MAX_AGE_MILLIS) {
                // The answer was spoken first, so its picture may be too old to point from. Rather than show "the
                // screen changed", ask the same thing about the screen as it is now and go straight to the steps.
                val q = lastQuestion
                val words = q?.text ?: answer.heard?.takeIf { q?.audio != null }
                val action =
                    when {
                        q == null || q.action == ScreenAction.Next -> ScreenAction.Explain
                        q.audio != null -> if (words != null) ScreenAction.Ask else ScreenAction.Explain
                        else -> q.action
                    }
                ask(action, text = words.takeIf { action == ScreenAction.Ask }, guideAfter = true)
                return
            }
            startGuide(answer, pic, quietFirst = false)
        }

        /** The guide's "Look again": a fresh picture, the next step, straight back onto the screen. */
        fun onLookAgain() {
            bus.showGuide(null)
            ask(ScreenAction.Next, guideAfter = true)
        }

        /** The guide closed while sharing: the card comes back with the last answer. */
        fun onGuideClosed() {
            bus.showGuide(null)
            _state.update { it.copy(open = true) }
        }

        /**
         * "Do this for me": the words for a new chat, or null when there is nothing to hand over. Only the words go;
         * never the picture. The user reads them in the app and sends them.
         */
        fun handOff(): String? {
            val s = _state.value
            val goal = (s.answer?.suggestedGoal ?: s.answer?.heard)?.trim().orEmpty()
            return goal.takeIf { it.length >= MIN_GOAL }
        }

        /** The share has ended: stop everything, and the server forgets the conversation. */
        fun end() {
            val id = bus.liveSession(clock())
            reset()
            showWords = false
            _state.update { it.copy(showWords = false) }
            bus.forgetSession()
            bus.showGuide(null)
            if (id != null) scope.launch { screens.endSession(id) }
        }

        private fun reset() {
            asking?.cancel()
            listening?.cancel()
            speakingJob?.cancel()
            recorder.cancel()
            player.stop()
            voice.stop()
            picture = null
            clips = emptyList()
            stepClips.clear()
            lastQuestion = null
            _state.value = LiveUiState(showWords = showWords)
        }

        // --- listening ---

        private fun listen(followUp: Boolean) {
            if (asking?.isActive == true) return
            onStopSpeaking()
            if (!system.micAllowed()) {
                problem(LiveProblem.MicOff)
                return
            }
            if (!recorder.start()) {
                problem(LiveProblem.MicBusy)
                return
            }
            val wasAnswer = _state.value.phase == LivePhase.Answer
            warm()
            _state.update {
                it.copy(
                    phase = LivePhase.Listening,
                    followUp = followUp && wasAnswer,
                    problem = null,
                    level = 0f,
                    open = true,
                )
            }
            val detector = SilenceDetector(noSpeechMillis = if (followUp) FOLLOW_UP_WAIT_MILLIS else FIRST_WAIT_MILLIS)
            listening?.cancel()
            listening =
                scope.launch {
                    var elapsed = 0L
                    while (true) {
                        delay(POLL_MILLIS)
                        elapsed += POLL_MILLIS
                        val level = recorder.level()
                        _state.update { it.copy(level = (level / LOUD).coerceIn(0f, 1f)) }
                        when (detector.feed(level, elapsed)) {
                            SilenceDetector.Verdict.Continue -> {
                                Unit
                            }

                            SilenceDetector.Verdict.Done -> {
                                listening = null
                                finishListening()
                                return@launch
                            }

                            SilenceDetector.Verdict.NothingSaid -> {
                                recorder.cancel()
                                listening = null
                                quiet()
                                return@launch
                            }
                        }
                    }
                }
        }

        /** Nothing was said: back to the answer (if there is one) or to "Tap the bubble to talk". */
        private fun quiet() {
            _state.update {
                it.copy(
                    phase = if (it.answer != null) LivePhase.Answer else LivePhase.Ready,
                    followUp = false,
                    level = 0f,
                )
            }
        }

        private fun finishListening() {
            listening?.cancel()
            listening = null
            val followUp = _state.value.followUp
            val recording = recorder.stop()
            if (recording == null || recording.durationMillis < VoiceRecorder.MIN_MILLIS) {
                quiet()
                return
            }
            heardFollowUp = followUp
            ask(ScreenAction.Ask, audio = SpokenQuestion(recording.bytes, recording.mimeType))
        }

        private fun cancelListening() {
            if (_state.value.phase != LivePhase.Listening) return
            listening?.cancel()
            listening = null
            recorder.cancel()
            quiet()
        }

        // --- asking ---

        private fun ask(
            action: ScreenAction,
            audio: SpokenQuestion? = null,
            guideAfter: Boolean = false,
            text: String? = null,
        ) {
            if (asking?.isActive == true) return
            if (audio == null) heardFollowUp = false
            onStopSpeaking()
            bus.asked(clock())
            _state.update {
                it.copy(phase = LivePhase.Looking, action = action, problem = null, followUp = false, open = true)
            }
            asking =
                scope.launch {
                    val grabber = bus.grabber
                    when (val outcome = grabber?.grab() ?: CaptureOutcome.Failed) {
                        CaptureOutcome.Secure -> {
                            problem(LiveProblem.Secure)
                        }

                        CaptureOutcome.Failed -> {
                            problem(LiveProblem.CaptureFailed)
                        }

                        is CaptureOutcome.Picture -> {
                            picture = outcome
                            val lang = language
                            val session = bus.liveSession(clock())
                            val q =
                                ScreenQuestion(
                                    action =
                                        if (action == ScreenAction.Next &&
                                            session == null
                                        ) {
                                            ScreenAction.Explain
                                        } else {
                                            action
                                        },
                                    picture = outcome.picture,
                                    sessionId = session,
                                    text = text,
                                    audio = audio,
                                    language = lang,
                                    targetLanguage = if (action == ScreenAction.Translate) lang else null,
                                    ocr = outcome.text,
                                )
                            lastQuestion = q
                            lastKey = UUID.randomUUID().toString()
                            send(q, lastKey, guideAfter)
                        }
                    }
                }
        }

        /** Sends a question again (Try again): same picture, same key, so the server answers it once. */
        private fun run(
            q: ScreenQuestion,
            key: String,
            guideAfter: Boolean,
        ) {
            if (asking?.isActive == true) return
            onStopSpeaking()
            _state.update { it.copy(phase = LivePhase.Looking, action = q.action, problem = null) }
            asking = scope.launch { send(q, key, guideAfter) }
        }

        private suspend fun send(
            q: ScreenQuestion,
            key: String,
            guideAfter: Boolean,
        ) {
            when (val r = screens.ask(key, q)) {
                is ScreenResult.Success -> {
                    answered(r.value, guideAfter)
                }

                is ScreenResult.Failure -> {
                    if (r.error == ScreenError.SessionGone && q.sessionId != null) {
                        // The earlier conversation expired: ask again as a new one, with the same picture.
                        bus.forgetSession()
                        val fresh =
                            q.copy(
                                sessionId = null,
                                action = if (q.action == ScreenAction.Next) ScreenAction.Explain else q.action,
                            )
                        lastQuestion = fresh
                        lastKey = UUID.randomUUID().toString()
                        send(fresh, lastKey, guideAfter)
                    } else if (r.error == ScreenError.NotHeard) {
                        // A sound that was not words (a cough, the TV): do nothing at all, say nothing.
                        quiet()
                    } else {
                        problem(problemOf(r.error))
                    }
                }
            }
        }

        private fun answered(
            answer: ScreenAnswer,
            guideAfter: Boolean,
        ) {
            answer.sessionId.ifBlank { null }?.let { bus.rememberSession(it, clock()) }
            bus.heardIn(answer.language)
            // Fetched at once, all together: the first piece plays the moment it is ready.
            clips = answer.audioParts.map { fetch(it) }
            stepClips.clear()
            _state.update {
                it.copy(
                    phase = LivePhase.Answer,
                    answer = answer,
                    canReplay = answer.audioParts.isNotEmpty(),
                    voiceFailed = false,
                    expanded = false,
                    problem = null,
                    turns = (it.turns + turnOf(answer)).takeLast(MAX_TURNS),
                )
            }
            showChip()
            if (guideAfter && answer.steps.isNotEmpty()) {
                // From the guide: straight back onto the screen; the guide speaks each step itself.
                onShowMe()
                return
            }
            val pic = picture
            if (answer.scam == null && pic != null && answer.steps.firstOrNull()?.target != null) {
                // A plan that starts on this screen: Pambi says it and points at once; no extra tap on "Show me".
                speak(listenAfter = false)
                startGuide(answer, pic, quietFirst = answer.audioParts.isNotEmpty())
                return
            }
            // A scam verdict is the end of that thread: Pambi says it once and does not listen again by itself, so
            // the bubble does not loop back into the scam check. A tap on the bubble asks something new.
            speak(listenAfter = answer.scam == null)
        }

        private fun showChip() {
            chipJob?.cancel()
            _state.update { it.copy(chip = true) }
            // A scam verdict keeps its ways out (Call 1930, Report scam) longer, since the spoken verdict alone can
            // take longer than a few seconds, but not forever: they stay reachable under More.
            val millis = if (_state.value.answer?.scam != null) SCAM_CHIP_MILLIS else CHIP_MILLIS
            chipJob =
                scope.launch {
                    delay(millis)
                    _state.update { it.copy(chip = false) }
                }
        }

        /** Puts away the next thing by the bubble now (the user pressed Stop or tucked the card away). */
        private fun hideChip() {
            chipJob?.cancel()
            _state.update { it.copy(chip = false) }
        }

        private var chipJob: Job? = null

        private fun startGuide(
            answer: ScreenAnswer,
            pic: CaptureOutcome.Picture,
            quietFirst: Boolean,
        ) {
            answer.steps.mapNotNull { it.audio }.forEach { stepClip(it) }
            bus.showGuide(
                GuideRequest(
                    sessionId = answer.sessionId,
                    steps = answer.steps,
                    index = 0,
                    captured = pic.picture.screen,
                    capturedAtMillis = pic.capturedAtMillis,
                    moreSteps = answer.moreSteps,
                    language = answer.language,
                    quietFirst = quietFirst,
                ),
            )
        }

        private fun turnOf(answer: ScreenAnswer): LiveTurn {
            val q = lastQuestion
            val heard = answer.heard?.takeIf { it.isNotBlank() } ?: q?.text?.takeIf { it.isNotBlank() }
            return LiveTurn(heard = heard, action = q?.action ?: ScreenAction.Ask, answer = answer.text)
        }

        /** Something went wrong: Pambi says what and what to do (voice first); the words show only if it can't. */
        private fun problem(p: LiveProblem) {
            _state.update {
                it.copy(phase = LivePhase.Problem, problem = p, followUp = false, voiceFailed = false, speaking = false)
            }
            speakingJob?.cancel()
            player.stop()
            speakingJob =
                scope.launch {
                    _state.update { it.copy(speaking = true) }
                    val said =
                        try {
                            voice.sayProblem(p, language)
                        } finally {
                            _state.update { it.copy(speaking = false) }
                        }
                    if (!said) _state.update { s -> if (s.problem == p) s.copy(voiceFailed = true) else s }
                }
        }

        // --- speaking ---

        private fun speak(listenAfter: Boolean) {
            val parts = clips
            speakingJob?.cancel()
            speakingJob =
                scope.launch {
                    var spoke = 0
                    if (parts.isNotEmpty()) {
                        _state.update { it.copy(speaking = true) }
                        try {
                            for (part in parts) {
                                val clip = part.await() ?: continue
                                player.play(clip.bytes, clip.mimeType)
                                spoke++
                            }
                        } finally {
                            _state.update { it.copy(speaking = false) }
                        }
                    }
                    if (spoke == 0) {
                        // No voice of Pambi's came: the phone's own voice says the answer. Words only if that fails.
                        val answer = _state.value.answer
                        _state.update { it.copy(canReplay = false, speaking = answer != null) }
                        val said =
                            try {
                                answer != null && voice.say(answer.text, answer.language?.ifBlank { null } ?: language)
                            } finally {
                                _state.update { it.copy(speaking = false) }
                            }
                        if (!said) _state.update { it.copy(voiceFailed = true) }
                    }
                    val s = _state.value
                    if (listenAfter && s.phase == LivePhase.Answer && s.open && bus.guide.value == null) {
                        listen(followUp = true)
                    }
                }
        }

        companion object {
            const val MIN_GOAL = 3

            /** Turns kept for "Conversation"; older ones drop off. In memory only, gone when the share ends. */
            const val MAX_TURNS = 30
            const val POLL_MILLIS = 100L

            /** After a tap on the bubble, the user has this long to start speaking. */
            const val FIRST_WAIT_MILLIS = 8_000L

            /** After an answer, Pambi listens this long for a follow-up. */
            const val FOLLOW_UP_WAIT_MILLIS = 10_000L

            /** How long the one next thing stays by the bubble after an answer. */
            const val CHIP_MILLIS = 8_000L

            /** How long a scam verdict's ways out (Call 1930, Report scam) stay by the bubble. */
            const val SCAM_CHIP_MILLIS = 20_000L

            /** A loudness that fills the listening bars. */
            private const val LOUD = 8_000f

            fun problemOf(error: ScreenError): LiveProblem =
                when (error) {
                    ScreenError.Network -> LiveProblem.Network
                    ScreenError.NotHeard -> LiveProblem.NotHeard
                    ScreenError.TooLarge -> LiveProblem.TooLarge
                    ScreenError.RateLimited -> LiveProblem.RateLimited
                    ScreenError.ConsentNeeded -> LiveProblem.ConsentNeeded
                    ScreenError.SignedOut -> LiveProblem.SignedOut
                    ScreenError.Unavailable -> LiveProblem.Unavailable
                    ScreenError.SessionGone, ScreenError.Unknown -> LiveProblem.Unknown
                }
        }
    }
