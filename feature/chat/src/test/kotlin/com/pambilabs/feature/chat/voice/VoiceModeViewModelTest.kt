package com.pambilabs.feature.chat.voice

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.voice.LocalSpeaker
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.data.voice.VoiceRecorder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceModeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val backendSpeaking = MutableStateFlow(false)
    private val phoneSpeaking = MutableStateFlow(false)
    private var polls = 0

    /** Speech for the first two seconds of the first turn, with the dips words have; quiet after that. */
    private val recorder =
        mockk<VoiceRecorder>(relaxed = true) {
            every { start() } returns true
            every { level() } answers {
                polls++
                if (polls in 4..20 && polls % 8 != 0) 9_000 else 300
            }
            every { stop() } returns Recording(ByteArray(10), "audio/mp4", 2_000)
        }
    private val chat =
        mockk<ChatRepository>(relaxed = true) {
            every { messages(any()) } returns messages
            every { speaking } returns backendSpeaking
        }
    private val speaker =
        mockk<LocalSpeaker>(relaxed = true) {
            every { speaking } returns phoneSpeaking
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = VoiceModeViewModel(SavedStateHandle(mapOf("chatId" to "c1")), chat, recorder, speaker)

    private fun msg(
        id: String,
        text: String,
        link: MessageLink? = null,
    ) = ChatMessage(id, Sender.Pambi, text, SendState.Sent, 0L, link = link)

    /** The backend hears the recording, shows it back, answers, and (when [speaks]) says the answer aloud. */
    private fun TestScope.backendAnswers(
        reply: ChatMessage,
        speaks: Boolean = true,
    ) {
        coEvery { chat.sendVoice("c1", any()) } answers {
            backgroundScope.launch {
                delay(500)
                messages.value = messages.value + msg("echo", "🎤 book a bus to Pune") + reply
                if (speaks) {
                    delay(1_500)
                    backendSpeaking.value = true
                    delay(3_000)
                    backendSpeaking.value = false
                }
            }
            SendResult.Delivered
        }
    }

    @Test
    fun `a turn listens, sends on silence, shows both sides, waits for Pambi's voice and listens again`() =
        runTest(dispatcher) {
            backendAnswers(msg("r1", "Which day do you want to go?"))
            val vm = viewModel()
            vm.onOpen(Locale.ENGLISH, "needs you")
            runCurrent()
            assertEquals(VoicePhase.Listening, vm.uiState.value.phase)

            advanceTimeBy(4_200) // 2 s of speech, then 1.8 s of quiet
            coVerify(exactly = 1) { chat.sendVoice("c1", any()) }

            advanceTimeBy(2_500)
            assertEquals(VoicePhase.Speaking, vm.uiState.value.phase)
            assertEquals("book a bus to Pune", vm.uiState.value.heard)
            assertEquals("Which day do you want to go?", vm.uiState.value.reply)

            advanceTimeBy(5_000)
            assertEquals(VoicePhase.Listening, vm.uiState.value.phase)
            verify(exactly = 2) { recorder.start() }
            // The backend spoke, so the phone did not.
            verify(exactly = 0) { speaker.speak(any(), any()) }
            vm.onEnd()
        }

    @Test
    fun `without the backend's voice the phone reads the reply in the app language`() =
        runTest(dispatcher) {
            backendAnswers(msg("r1", "**Done.** Your bus is at 9."), speaks = false)
            val vm = viewModel()
            vm.onOpen(Locale.forLanguageTag("hi"), "needs you")
            advanceTimeBy(4_200 + 500 + VoiceModeViewModel.AUDIO_WAIT_MILLIS + 200)
            verify { speaker.speak("Done. Your bus is at 9.", Locale.forLanguageTag("hi")) }
            vm.onEnd()
        }

    @Test
    fun `a reply that needs the user's OK stops the loop and offers the review, never approving`() =
        runTest(dispatcher) {
            val review = MessageLink("pambi-review:t1", "Review", LinkKind.Review)
            backendAnswers(msg("r1", "Your cart is ready. Please check it.", review))
            val vm = viewModel()
            vm.onOpen(Locale.ENGLISH, "Pambi needs your OK")
            advanceUntilIdle()
            val s = vm.uiState.value
            assertEquals(VoicePhase.NeedsYou, s.phase)
            assertTrue(s.needsYou)
            assertEquals(review, s.reviewLink)
            verify { speaker.speak("Pambi needs your OK", Locale.ENGLISH) }
            // It did not listen again, and nothing else was sent.
            verify(exactly = 1) { recorder.start() }
            coVerify(exactly = 1) { chat.sendVoice(any(), any()) }
            coVerify(exactly = 0) { chat.send(any(), any()) }
        }

    @Test
    fun `nothing said pauses without sending`() =
        runTest(dispatcher) {
            every { recorder.level() } returns 300
            val vm = viewModel()
            vm.onOpen(Locale.ENGLISH, "")
            advanceTimeBy(VoiceModeViewModel.NO_SPEECH_MILLIS + 200)
            assertEquals(VoicePhase.Paused, vm.uiState.value.phase)
            assertEquals(VoiceModeNotice.NothingHeard, vm.uiState.value.notice)
            verify { recorder.cancel() }
            coVerify(exactly = 0) { chat.sendVoice(any(), any()) }
        }

    @Test
    fun `no connection pauses with a notice`() =
        runTest(dispatcher) {
            coEvery { chat.sendVoice(any(), any()) } returns SendResult.Retryable
            val vm = viewModel()
            vm.onOpen(Locale.ENGLISH, "")
            advanceUntilIdle()
            assertEquals(VoicePhase.Paused, vm.uiState.value.phase)
            assertEquals(VoiceModeNotice.NoConnection, vm.uiState.value.notice)
        }

    @Test
    fun `stop throws the recording away, talk listens again, end closes`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onOpen(Locale.ENGLISH, "")
            advanceTimeBy(1_000)
            vm.onStop()
            assertEquals(VoicePhase.Paused, vm.uiState.value.phase)
            verify { recorder.cancel() }
            advanceTimeBy(20_000)
            coVerify(exactly = 0) { chat.sendVoice(any(), any()) }

            vm.onTalk()
            runCurrent()
            assertEquals(VoicePhase.Listening, vm.uiState.value.phase)
            vm.onEnd()
            assertFalse(vm.uiState.value.isOpen)
            verify { chat.stopSpeaking() }
        }

    @Test
    fun `the microphone being busy pauses with a notice`() =
        runTest(dispatcher) {
            every { recorder.start() } returns false
            val vm = viewModel()
            vm.onOpen(Locale.ENGLISH, "")
            runCurrent()
            assertEquals(VoiceModeNotice.MicUnavailable, vm.uiState.value.notice)
            assertNull(vm.uiState.value.heard)
        }

    @Test
    fun `long replies are cut at a sentence for the phone's voice`() {
        val long = "First sentence. " + "x".repeat(500)
        assertEquals("First sentence.", forSpeaking(long))
        assertEquals("Plain words", forSpeaking("_Plain_ `words`"))
    }
}
