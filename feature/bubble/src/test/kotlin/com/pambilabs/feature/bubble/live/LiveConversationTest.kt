package com.pambilabs.feature.bubble.live

import com.pambilabs.core.data.screen.AnswerAudio
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.screen.GuideGesture
import com.pambilabs.core.data.screen.GuideStep
import com.pambilabs.core.data.screen.GuideTarget
import com.pambilabs.core.data.screen.NormBox
import com.pambilabs.core.data.screen.ScamAction
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.data.screen.ScamCheck
import com.pambilabs.core.data.screen.ScamVerdict
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenAnswer
import com.pambilabs.core.data.screen.ScreenError
import com.pambilabs.core.data.screen.ScreenGeometry
import com.pambilabs.core.data.screen.ScreenHelpRepository
import com.pambilabs.core.data.screen.ScreenInfo
import com.pambilabs.core.data.screen.ScreenPicture
import com.pambilabs.core.data.screen.ScreenQuestion
import com.pambilabs.core.data.screen.ScreenResult
import com.pambilabs.core.data.screen.Sensitivity
import com.pambilabs.core.data.screen.SpokenAnswerRef
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.BubbleSystem
import com.pambilabs.feature.bubble.CaptureOutcome
import com.pambilabs.feature.bubble.capture.GuideFreshness
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveConversationTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val screen = ScreenGeometry(1080, 2400, 0)

    /** The phone's clock; each picture is stamped with it when taken. */
    private var now = 2_000L

    private fun picture(n: Int) = CaptureOutcome.Picture(ScreenPicture(byteArrayOf(n.toByte()), 0.5, screen), now)

    /** Each grab is a new picture of the screen, numbered 1, 2, 3… */
    private var grabs = 0
    private val bus =
        BubbleBus().apply {
            grabber = { picture(++grabs) }
        }
    private val questions = mutableListOf<ScreenQuestion>()
    private val screens = mockk<ScreenHelpRepository>(relaxed = true)

    /** Loudness the microphone gives, one value per 100 ms poll; quiet after the list runs out. */
    private val levels = ArrayDeque<Int>()
    private val recorder =
        mockk<VoiceRecorder>(relaxed = true) {
            every { start() } returns true
            every { level() } answers { levels.removeFirstOrNull() ?: 200 }
            every { stop() } returns Recording(byteArrayOf(9), "audio/mp4", 2_000)
        }
    private val player = mockk<AudioPlayer>(relaxed = true)
    private val locale = mockk<LocaleManager> { every { currentLanguage() } returns SupportedLanguage.HINDI }
    private var micAllowed = true
    private val system = mockk<BubbleSystem> { every { micAllowed() } answers { micAllowed } }

    private val step =
        GuideStep(
            1,
            "Display दबाइए",
            GuideTarget(NormBox(0.1f, 0.3f, 0.9f, 0.36f), "Display", 0.9f),
            finalAction = false,
            gesture = GuideGesture.Tap,
        )

    /** Answers whose first step is not on this screen: Pambi talks, then listens (no guide starts by itself). */
    private var talkOnly = false

    private fun answer(
        session: String = "scr-1",
        steps: List<GuideStep> = listOf(if (talkOnly) step.copy(target = null) else step),
    ) = ScreenAnswer(
        sessionId = session,
        turn = 1,
        heard = "dark mode kaise karun",
        language = "hi-IN",
        screen = ScreenInfo("settings", readable = true, sensitive = Sensitivity.None),
        text = "Settings में Display खोलिए।",
        audio = SpokenAnswerRef("spk-1", "audio/mpeg"),
        steps = steps,
        moreSteps = true,
        caution = null,
        suggestedGoal = "Dark mode चालू करना",
        scam = null,
    )

    private fun answers(vararg results: ScreenResult<ScreenAnswer>) {
        val q = slot<ScreenQuestion>()
        val queue = ArrayDeque(results.toList())
        coEvery { screens.ask(any(), capture(q)) } answers {
            questions += q.captured
            queue.removeFirstOrNull() ?: ScreenResult.Success(answer())
        }
        coEvery { screens.audio(any()) } returns ScreenResult.Success(AnswerAudio(byteArrayOf(7), "audio/mpeg"))
    }

    private var storedWords = false
    private val prefs = mockk<BubblePrefs>(relaxed = true) { every { showWords } answers { flowOf(storedWords) } }

    /** The phone's own voice: records what it was asked to say; [works] false = no voice for the language. */
    private val voice =
        object : PhoneVoice {
            val said = mutableListOf<String>()
            val problems = mutableListOf<LiveProblem>()
            var works = true

            override suspend fun say(
                text: String,
                language: String?,
            ): Boolean {
                said += text
                return works
            }

            override suspend fun sayProblem(
                problem: LiveProblem,
                language: String?,
            ): Boolean {
                problems += problem
                return works
            }

            override suspend fun sayLine(
                line: Int,
                language: String?,
            ): Boolean = works

            override fun stop() = Unit
        }

    private fun live() =
        LiveConversation(screens, recorder, player, bus, locale, system, prefs, voice).also { it.clock = { now } }

    /** Speaks for [millis] (loud), then goes quiet. */
    private fun speak(millis: Long) = repeat((millis / 100).toInt()) { levels.addLast(9_000) }

    private fun TestScope.idle() {
        runCurrent()
        advanceUntilIdle()
    }

    @Test
    fun `listening stops by itself when the user stops speaking, and the question goes with a fresh picture`() =
        runTest(dispatcher) {
            talkOnly = true
            answers()
            val live = live()
            speak(1_500)
            live.begin(LiveStart.Listen)
            runCurrent()
            assertEquals(LivePhase.Listening, live.state.value.phase)
            advanceTimeBy(1_500 + SilenceDetector.SILENCE_MILLIS + 300)
            runCurrent()
            verify { recorder.stop() }
            val q = questions.single()
            assertEquals(ScreenAction.Ask, q.action)
            assertEquals(1, grabs, "the picture is taken after the question, so it shows the screen now")
            assertEquals("hi-IN", q.language)
            assertNotNull(live.state.value.answer)
            assertTrue(live.state.value.followUp, "answered, spoken, and listening for a follow-up")
            assertEquals(screen, q.picture.screen)
        }

    @Test
    fun `every question looks at the screen again and continues the same conversation`() =
        runTest(dispatcher) {
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            live.onTuckAway()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            assertEquals(2, questions.size)
            assertEquals(2, grabs)
            assertEquals(
                1,
                questions[0]
                    .picture.jpeg
                    .single()
                    .toInt(),
            )
            assertEquals(
                2,
                questions[1]
                    .picture.jpeg
                    .single()
                    .toInt(),
                "the second answer is about the new screen",
            )
            assertNull(questions[0].sessionId)
            assertEquals("scr-1", questions[1].sessionId)
            verify { recorder.cancel() }
        }

    private val likelyScam =
        ScamCheck(
            available = true,
            verdict = ScamVerdict.LikelyScam,
            scamType = "kyc_bank_update",
            reasons = emptyList(),
            actions = listOf(ScamAction("a1", ScamActionKind.Call, "Call 1930", "tel:1930")),
            degraded = false,
            checkId = "scm-1",
        )

    @Test
    fun `a scam verdict is said once and Pambi does not listen again by itself`() =
        runTest(dispatcher) {
            talkOnly = true
            answers(ScreenResult.Success(answer().copy(scam = likelyScam)))
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.ScamCheck)
            runCurrent()
            coVerify { player.play(any(), "audio/mpeg") }
            assertEquals(LivePhase.Answer, live.state.value.phase, "no loop back into listening after a scam verdict")
            assertTrue(live.state.value.chip, "Call 1930 and Report scam show after the verdict")
            advanceTimeBy(LiveConversation.SCAM_CHIP_MILLIS + 200)
            runCurrent()
            assertEquals(false, live.state.value.chip, "the scam buttons go away by themselves")
        }

    @Test
    fun `Stop puts a scam verdict's buttons away`() =
        runTest(dispatcher) {
            talkOnly = true
            answers(ScreenResult.Success(answer().copy(scam = likelyScam)))
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.ScamCheck)
            runCurrent()
            assertTrue(live.state.value.chip)
            live.onStopVoice()
            runCurrent()
            assertEquals(false, live.state.value.chip)
            assertEquals(false, live.state.value.speaking)
        }

    @Test
    fun `after the answer is spoken Pambi listens for a follow-up, and stops if nothing is said`() =
        runTest(dispatcher) {
            talkOnly = true
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            coVerify { player.play(any(), "audio/mpeg") }
            val s = live.state.value
            assertEquals(LivePhase.Listening, s.phase)
            assertTrue(s.followUp, "the answer stays on the card while it listens")
            advanceTimeBy(LiveConversation.FOLLOW_UP_WAIT_MILLIS + 200)
            runCurrent()
            assertEquals(LivePhase.Answer, live.state.value.phase)
            assertEquals(1, questions.size, "nothing is sent when nothing was said")
        }

    @Test
    fun `a screen that hides itself is never sent`() =
        runTest(dispatcher) {
            answers()
            bus.grabber = { CaptureOutcome.Secure }
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.ScamCheck)
            idle()
            assertEquals(LivePhase.Problem, live.state.value.phase)
            assertEquals(LiveProblem.Secure, live.state.value.problem)
            assertTrue(questions.isEmpty())
            assertEquals(listOf(LiveProblem.Secure), voice.problems, "a problem is said, not shown")
            assertEquals(false, live.state.value.voiceFailed)
        }

    @Test
    fun `a problem shows as words only when the phone cannot say it either`() =
        runTest(dispatcher) {
            answers()
            voice.works = false
            bus.grabber = { CaptureOutcome.Failed }
            val live = live()
            live.onQuick(ScreenAction.Explain)
            idle()
            assertEquals(LiveProblem.CaptureFailed, live.state.value.problem)
            assertTrue(live.state.value.voiceFailed)
        }

    @Test
    fun `without the microphone the buttons still work`() =
        runTest(dispatcher) {
            answers()
            micAllowed = false
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            assertEquals(LiveProblem.MicOff, live.state.value.problem)
            verify(exactly = 0) { recorder.start() }
            live.onQuick(ScreenAction.Translate)
            runCurrent()
            assertEquals(ScreenAction.Translate, questions.single().action)
            assertEquals("hi-IN", questions.single().targetLanguage)
        }

    @Test
    fun `looking again from the guide asks for the next step and goes straight back onto the screen`() =
        runTest(dispatcher) {
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            live.onShowMe()
            assertNotNull(bus.guide.value)
            live.onLookAgain()
            runCurrent()
            assertEquals(ScreenAction.Next, questions.last().action)
            assertEquals("scr-1", questions.last().sessionId)
            assertEquals(2, grabs)
            val guide = bus.guide.value
            assertNotNull(guide)
            assertEquals(now, guide!!.capturedAtMillis, "the guide points from the new picture")
        }

    @Test
    fun `an expired conversation is asked again as a new one with the same picture`() =
        runTest(dispatcher) {
            answers(ScreenResult.Success(answer()), ScreenResult.Failure(ScreenError.SessionGone))
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            live.onTuckAway()
            live.onQuick(ScreenAction.Translate)
            runCurrent()
            assertEquals(3, questions.size)
            assertNull(questions[2].sessionId)
            assertSame(questions[1].picture, questions[2].picture)
            assertNotNull(live.state.value.answer)
            assertNull(live.state.value.problem)
        }

    @Test
    fun `do this for me hands over only the words, and ending the share forgets the conversation`() =
        runTest(dispatcher) {
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            assertEquals("Dark mode चालू करना", live.handOff())
            live.end()
            runCurrent()
            coVerify { screens.endSession("scr-1") }
            assertEquals(LiveUiState(), live.state.value)
            assertNull(bus.liveSession(System.currentTimeMillis()))
        }

    @Test
    fun `a plan that starts on this screen points at once, without saying step one twice`() =
        runTest(dispatcher) {
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.Explain)
            idle()
            val guide = bus.guide.value
            assertNotNull(guide, "the guide starts with the answer")
            assertEquals(true, guide?.quietFirst)
            assertEquals(LivePhase.Answer, live.state.value.phase)
        }

    @Test
    fun `a sound that was not words is ignored silently, and the bubble listens again on a tap`() =
        runTest(dispatcher) {
            talkOnly = true
            answers(
                ScreenResult.Success(answer()),
                ScreenResult.Failure(ScreenError.NotHeard),
                ScreenResult.Failure(ScreenError.NotHeard),
            )
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            // The TV, heard while listening for a follow-up.
            speak(1_000)
            advanceTimeBy(1_000 + SilenceDetector.SILENCE_MILLIS + 300)
            runCurrent()
            assertEquals(2, questions.size)
            assertEquals(LivePhase.Answer, live.state.value.phase)
            assertNull(live.state.value.problem, "no error for a sound nobody meant as a question")
            // Not words even on a tap: still no error popup; the bubble just goes quiet and a tap listens again.
            live.onBubbleTap()
            runCurrent()
            speak(1_000)
            advanceTimeBy(1_000 + SilenceDetector.SILENCE_MILLIS + 300)
            runCurrent()
            assertNull(live.state.value.problem)
            live.onBubbleTap()
            runCurrent()
            assertEquals(LivePhase.Listening, live.state.value.phase)
            assertEquals(3, questions.size, "the same recording is not sent again")
        }

    @Test
    fun `the answer is spoken in pieces, in order, and the first plays without waiting for the rest`() =
        runTest(dispatcher) {
            val parts = listOf(SpokenAnswerRef("spk-a", "audio/mpeg"), SpokenAnswerRef("spk-b", "audio/mpeg"))
            answers(ScreenResult.Success(answer().copy(audioParts = parts)))
            val second = CompletableDeferred<ScreenResult<AnswerAudio>>()
            coEvery { screens.audio(parts[0]) } returns ScreenResult.Success(AnswerAudio(byteArrayOf(1), "audio/mpeg"))
            coEvery { screens.audio(parts[1]) } coAnswers { second.await() }
            val played = mutableListOf<Byte>()
            coEvery { player.play(any(), any()) } answers { played += firstArg<ByteArray>().single() }
            val live = live()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            assertEquals(listOf<Byte>(1), played, "the first sentence plays while the rest is still being made")
            assertTrue(live.state.value.speaking)
            second.complete(ScreenResult.Success(AnswerAudio(byteArrayOf(2), "audio/mpeg")))
            runCurrent()
            assertEquals(listOf<Byte>(1, 2), played)
            assertEquals(false, live.state.value.voiceFailed)
        }

    @Test
    fun `when no voice of Pambi's comes the phone says the answer, and words show only if that fails too`() =
        runTest(dispatcher) {
            talkOnly = true
            answers()
            coEvery { screens.audio(any()) } returns ScreenResult.Failure(ScreenError.Network)
            val live = live()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            assertEquals(listOf("Settings में Display खोलिए।"), voice.said)
            assertEquals(false, live.state.value.voiceFailed, "voice only: no words on screen")
            assertEquals(false, live.state.value.canReplay)
            voice.works = false
            live.onStopVoice()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            assertTrue(live.state.value.voiceFailed)
        }

    @Test
    fun `Stop while listening sends nothing, and Stop while speaking does not listen again`() =
        runTest(dispatcher) {
            talkOnly = true
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            speak(1_000)
            live.onStopVoice()
            advanceTimeBy(5_000)
            runCurrent()
            assertTrue(questions.isEmpty(), "nothing was sent")
            assertEquals(LivePhase.Ready, live.state.value.phase)
            verify { recorder.cancel() }

            val playing = CompletableDeferred<Unit>()
            coEvery { player.play(any(), any()) } coAnswers { playing.await() }
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            assertTrue(live.state.value.speaking)
            live.onStopVoice()
            runCurrent()
            advanceTimeBy(LiveConversation.FOLLOW_UP_WAIT_MILLIS + 1_000)
            runCurrent()
            assertEquals(false, live.state.value.speaking)
            assertEquals(LivePhase.Answer, live.state.value.phase, "stopped: Pambi does not listen by itself")
            verify(exactly = 1) { recorder.start() }
        }

    @Test
    fun `the conversation is kept for this share only`() =
        runTest(dispatcher) {
            talkOnly = true
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            speak(1_500)
            runCurrent()
            advanceTimeBy(1_500 + SilenceDetector.SILENCE_MILLIS + 300)
            runCurrent()
            live.onStopVoice()
            live.onQuick(ScreenAction.Translate)
            runCurrent()
            val turns = live.state.value.turns
            assertEquals(2, turns.size)
            assertEquals("dark mode kaise karun", turns[0].heard)
            assertEquals("Settings में Display खोलिए।", turns[0].answer)
            assertEquals(ScreenAction.Translate, turns[1].action)
            live.end()
            assertTrue(
                live.state.value.turns
                    .isEmpty(),
            )
        }

    @Test
    fun `guide steps are said in Pambi's voice, and in the phone's only when that voice cannot be had`() =
        runTest(dispatcher) {
            val voiced = step.copy(audio = SpokenAnswerRef("spk-step", "audio/mpeg"))
            answers(ScreenResult.Success(answer(steps = listOf(voiced))))
            coEvery { screens.audio(voiced.audio!!) } returns
                ScreenResult.Success(AnswerAudio(byteArrayOf(5), "audio/mpeg"))
            val live = live()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            live.onShowMe()
            runCurrent()
            coVerify(exactly = 1) { screens.audio(voiced.audio!!) }
            var phone = 0
            live.speakStep(voiced) { phone++ }
            runCurrent()
            coVerify { player.play(match { it.single() == 5.toByte() }, "audio/mpeg") }
            coVerify(exactly = 1) { screens.audio(voiced.audio!!) }
            assertEquals(0, phone)
            live.speakStep(step) { phone++ }
            assertEquals(1, phone, "no voice of Pambi's for this step: the phone says it")
        }

    @Test
    fun `starting to listen warms the server up, and words are for one share only`() =
        runTest(dispatcher) {
            answers()
            val live = live()
            live.begin(LiveStart.Listen)
            runCurrent()
            coVerify { screens.warm() }
            live.onToggleWords()
            runCurrent()
            assertTrue(live.state.value.showWords)
            coVerify(exactly = 0) { prefs.setShowWords(true) }
            live.end()
            assertEquals(false, live.state.value.showWords, "the next share is voice only again")
        }

    @Test
    fun `words an older version kept on are cleared, so the bubble is voice only`() =
        runTest(dispatcher) {
            storedWords = true
            val live = live()
            runCurrent()
            coVerify { prefs.setShowWords(false) }
            assertEquals(false, live.state.value.showWords)
        }

    @Test
    fun `Show me after a long spoken answer looks at the screen again instead of pointing from an old picture`() =
        runTest(dispatcher) {
            answers()
            val live = live()
            live.onQuick(ScreenAction.Explain)
            runCurrent()
            now += GuideFreshness.MAX_AGE_MILLIS + 5_000
            live.onShowMe()
            runCurrent()
            assertEquals(2, grabs, "a fresh picture of the screen as it is now")
            assertEquals(ScreenAction.Explain, questions.last().action, "the same question again")
            val guide = bus.guide.value
            assertNotNull(guide)
            assertEquals(now, guide!!.capturedAtMillis, "the guide points from the new picture")
        }
}
