package com.pambilabs.feature.bubble.ask

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.screen.AnswerAudio
import com.pambilabs.core.data.screen.GuideStep
import com.pambilabs.core.data.screen.GuideTarget
import com.pambilabs.core.data.screen.NormBox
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
import com.pambilabs.feature.bubble.CaptureOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AskViewModelTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val screen = ScreenGeometry(1080, 2400, 0)
    private val picture =
        CaptureOutcome.Picture(
            ScreenPicture(byteArrayOf(1), 0.5333, screen),
            capturedAtMillis = 1_000,
        )
    private val questions = mutableListOf<Pair<String, ScreenQuestion>>()
    private val screens = mockk<ScreenHelpRepository>(relaxed = true)
    private val recorder = mockk<VoiceRecorder>(relaxed = true) { every { start() } returns true }
    private val player = mockk<AudioPlayer>(relaxed = true)
    private val chats = mockk<ChatRepository>(relaxed = true)
    private val bus = BubbleBus()
    private val locale = mockk<LocaleManager> { every { currentLanguage() } returns SupportedLanguage.HINDI }

    private fun answer(
        steps: List<GuideStep> = listOf(step),
        goal: String? = "BESCOM बिल भरना",
        audio: SpokenAnswerRef? = SpokenAnswerRef("spk-1", "audio/mpeg"),
    ) = ScreenAnswer(
        sessionId = "scr-1",
        turn = 1,
        heard = "isko kaise bharun",
        language = "hi-IN",
        screen = ScreenInfo("bill_payment", readable = true, sensitive = Sensitivity.None),
        text = "यह बिजली का बिल है।",
        audio = audio,
        steps = steps,
        moreSteps = false,
        caution = null,
        suggestedGoal = goal,
        scam = null,
    )

    private val step =
        GuideStep(
            1,
            "नीला Pay Bill दबाइए",
            GuideTarget(NormBox(0.1f, 0.8f, 0.9f, 0.9f), "Pay Bill", 0.84f),
            finalAction = true,
        )

    private fun answers(vararg results: ScreenResult<ScreenAnswer>) {
        val key = slot<String>()
        val q = slot<ScreenQuestion>()
        val queue = ArrayDeque(results.toList())
        coEvery { screens.ask(capture(key), capture(q)) } answers {
            questions += key.captured to q.captured
            queue.removeFirstOrNull() ?: ScreenResult.Success(answer())
        }
        coEvery { screens.audio(any()) } returns ScreenResult.Success(AnswerAudio(byteArrayOf(7), "audio/mpeg"))
    }

    private fun vm(followUp: Boolean = false) =
        AskViewModel(
            SavedStateHandle(mapOf(AskViewModel.EXTRA_FOLLOW_UP to followUp)),
            screens,
            recorder,
            player,
            chats,
            bus,
            locale,
        )

    @Test
    fun `the panel draws nothing until the picture is taken, then listens at once`() {
        val vm = vm()
        assertEquals(AskPhase.Capturing, vm.state.value.phase)

        vm.onCapture(picture, micAllowed = true)

        assertEquals(AskPhase.Listening, vm.state.value.phase)
        verify { recorder.start() }
    }

    @Test
    fun `without the microphone allowed it waits on the question screen`() {
        val vm = vm()
        vm.onCapture(picture, micAllowed = false)
        assertEquals(AskPhase.Ready, vm.state.value.phase)
        verify(exactly = 0) { recorder.start() }
    }

    @Test
    fun `a hidden (FLAG_SECURE) screen is never sent`() {
        val vm = vm()
        vm.onCapture(CaptureOutcome.Secure, micAllowed = true)
        assertEquals(AskPhase.Secure, vm.state.value.phase)
        vm.onQuickAction(ScreenAction.Explain)
        coVerify(exactly = 0) { screens.ask(any(), any()) }
    }

    @Test
    fun `a spoken question is sent with the picture, answered, and the answer is spoken`() {
        answers()
        every { recorder.stop() } returns Recording(byteArrayOf(1, 2), "audio/mp4", 2_000)
        val vm = vm()
        vm.onCapture(picture, micAllowed = true)

        vm.onMicTapped()

        val (_, q) = questions.single()
        assertEquals(ScreenAction.Ask, q.action)
        assertEquals("audio/mp4", q.audio?.mimeType)
        assertEquals("hi-IN", q.language)
        assertNull(q.sessionId)
        val s = vm.state.value
        assertEquals(AskPhase.Answer, s.phase)
        assertEquals("isko kaise bharun", s.heard)
        assertTrue(s.canReplay)
        coVerify { player.play(byteArrayOf(7), "audio/mpeg") }
        assertEquals("scr-1", bus.liveSession(1_000))
    }

    @Test
    fun `a stray tap on the mic is not sent`() {
        answers()
        every { recorder.stop() } returns Recording(byteArrayOf(1), "audio/mp4", 200)
        val vm = vm()
        vm.onCapture(picture, micAllowed = true)
        vm.onMicTapped()
        assertEquals(AskPhase.Error, vm.state.value.phase)
        assertEquals(AskProblem.NotHeard, vm.state.value.problem)
        assertTrue(questions.isEmpty())
    }

    @Test
    fun `a quick action needs no words, and translate asks for the app's language`() {
        answers()
        val vm = vm()
        vm.onCapture(picture, micAllowed = true)

        vm.onQuickAction(ScreenAction.Translate)

        verify { recorder.cancel() }
        val q = questions.single().second
        assertEquals(ScreenAction.Translate, q.action)
        assertEquals("hi-IN", q.targetLanguage)
        assertNull(q.text)
        assertNull(q.audio)
    }

    @Test
    fun `a failure says what happened, and Try again repeats the same request with the same key`() {
        answers(ScreenResult.Failure(ScreenError.Network), ScreenResult.Success(answer()))
        val vm = vm()
        vm.onCapture(picture, micAllowed = false)

        vm.onQuickAction(ScreenAction.Explain)
        assertEquals(AskPhase.Error, vm.state.value.phase)
        assertEquals(AskProblem.Network, vm.state.value.problem)

        vm.onRetry()

        assertEquals(2, questions.size)
        assertEquals(questions[0].first, questions[1].first)
        assertEquals(AskPhase.Answer, vm.state.value.phase)
    }

    @Test
    fun `an expired session is asked again as a new one`() {
        bus.rememberSession("scr-old", 0)
        answers(ScreenResult.Failure(ScreenError.SessionGone), ScreenResult.Success(answer()))
        val vm = vm()
        vm.clock = { 1_000 }
        vm.onCapture(picture, micAllowed = false)

        vm.onQuickAction(ScreenAction.Explain)

        assertEquals("scr-old", questions[0].second.sessionId)
        assertNull(questions[1].second.sessionId)
        assertEquals(AskPhase.Answer, vm.state.value.phase)
    }

    @Test
    fun `Look again asks for the next step at once, in the same session`() {
        bus.rememberSession("scr-1", 0)
        answers()
        val vm = vm(followUp = true)
        vm.clock = { 1_000 }

        vm.onCapture(picture, micAllowed = true)

        val q = questions.single().second
        assertEquals(ScreenAction.Next, q.action)
        assertEquals("scr-1", q.sessionId)
        verify(exactly = 0) { recorder.start() }
    }

    @Test
    fun `Show me hands the steps and the picture's screen to the guide`() =
        runTest {
            answers()
            val vm = vm()
            vm.onCapture(picture, micAllowed = false)
            vm.onQuickAction(ScreenAction.Explain)

            vm.effect.test {
                vm.onShowMe()
                val guide = (awaitItem() as AskEffect.ShowGuide).request
                assertEquals(listOf(step), guide.steps)
                assertEquals(screen, guide.captured)
                assertEquals(1_000, guide.capturedAtMillis)
                assertEquals(0, guide.index)
                assertEquals("scr-1", guide.sessionId)
            }
        }

    @Test
    fun `Do this for me sends only the words the user checked, to a new chat, and ends the screen session`() =
        runTest {
            answers()
            val vm = vm()
            vm.onCapture(picture, micAllowed = false)
            vm.onQuickAction(ScreenAction.Explain)

            vm.onDoThisForMe()
            assertEquals(AskPhase.Handoff, vm.state.value.phase)
            assertEquals("BESCOM बिल भरना", vm.state.value.goalDraft)
            vm.onGoalChanged("BESCOM का ₹1,240 का बिल भरना")

            vm.effect.test {
                vm.onGoalConfirmed()
                val open = awaitItem() as AskEffect.OpenChat
                coVerify { chats.send(open.chatId, "BESCOM का ₹1,240 का बिल भरना") }
            }
            coVerify { screens.endSession("scr-1") }
            assertNull(bus.liveSession(1_000))
        }

    @Test
    fun `an empty goal cannot be started`() {
        val vm = vm()
        vm.onCapture(picture, micAllowed = false)
        vm.onDoThisForMe()
        vm.onGoalChanged(" ")
        vm.onGoalConfirmed()
        coVerify(exactly = 0) { chats.send(any(), any()) }
    }

    @Test
    fun `closing ends the session on the server`() =
        runTest {
            answers()
            val vm = vm()
            vm.onCapture(picture, micAllowed = false)
            vm.onQuickAction(ScreenAction.Explain)

            vm.effect.test {
                vm.onClose()
                assertEquals(AskEffect.Close, awaitItem())
            }
            coVerify { screens.endSession("scr-1") }
        }
}
