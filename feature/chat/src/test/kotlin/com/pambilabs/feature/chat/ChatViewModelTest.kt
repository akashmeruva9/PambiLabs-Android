package com.pambilabs.feature.chat

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.GovPortal
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.StepKind
import com.pambilabs.core.data.chat.StepStatus
import com.pambilabs.core.data.chat.TaskStep
import com.pambilabs.core.data.health.EmergencyAlerts
import com.pambilabs.core.data.health.EmergencyReason
import com.pambilabs.core.data.location.LocationExplained
import com.pambilabs.core.data.review.LiveViewResult
import com.pambilabs.core.data.review.SecureLink
import com.pambilabs.core.data.review.SecurePages
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutinesRepository
import com.pambilabs.core.data.routines.RoutinesResult
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.core.emergency.EmergencyCheck
import com.pambilabs.feature.chat.activity.ActivityPhase
import com.pambilabs.feature.chat.activity.ChatItem
import com.pambilabs.feature.chat.activity.StatusCheck
import com.pambilabs.feature.chat.activity.step
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    private val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val steps = MutableStateFlow<List<TaskStep>>(emptyList())
    private val chat =
        mockk<ChatRepository>(relaxed = true) {
            every { messages(any()) } returns messages
            every { activity(any()) } returns steps
        }

    private val recorder = mockk<VoiceRecorder>(relaxed = true)
    private val routines = mockk<RoutinesRepository>(relaxed = true)
    private val securePages = mockk<SecurePages>(relaxed = true)
    private val alerts = EmergencyAlerts()
    private val location =
        mockk<LocationExplained>(relaxed = true) {
            coEvery { isExplained() } returns false
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `state combines the conversation and the typed text`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                assertEquals(ChatUiState(locationExplained = false), awaitItem())

                vm.onInputChanged("Order")
                assertEquals("Order", awaitItem().input)

                messages.value = listOf(ChatMessage("1", Sender.User, "hi", SendState.Sent, 1))
                assertEquals(1, awaitItem().messages.size)
            }
        }

    @Test
    fun `send is disabled for blank input`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onInputChanged("   ")
                assertFalse(awaitItem().canSend)
                vm.onInputChanged("hi")
                assertTrue(awaitItem().canSend)
            }
        }

    @Test
    fun `sending clears the field and hands the text to the outbox`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onInputChanged("Book a bus")
                awaitItem()

                vm.onSend()

                assertEquals("", awaitItem().input)
            }
            coVerify { chat.send("chat-a", "Book a bus") }
        }

    @Test
    fun `blank text is never sent`() {
        val vm =
            ChatViewModel(
                SavedStateHandle(mapOf("chatId" to "chat-a")),
                chat,
                recorder,
                location,
                EmergencyCheck(alerts),
                routines,
                securePages,
            )
        vm.onInputChanged("  ")
        vm.onSend()
        coVerify(exactly = 0) { chat.send(any(), any()) }
    }

    @Test
    fun `retry is forwarded to the repository`() {
        val vm =
            ChatViewModel(
                SavedStateHandle(mapOf("chatId" to "chat-a")),
                chat,
                recorder,
                location,
                EmergencyCheck(alerts),
                routines,
                securePages,
            )
        vm.onRetry("m1")
        coVerify { chat.retry("m1") }
    }

    @Test
    fun `a prompt from Explore is prefilled but not sent`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a", "initialPrompt" to "Book a bus")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                assertEquals("Book a bus", expectMostRecentItem().input)
            }
            coVerify(exactly = 0) { chat.send(any(), any()) }
        }

    private fun heard(millis: Long = 3_000) = Recording(ByteArray(10) { 1 }, "audio/mp4", millis)

    @Test
    fun `tapping the microphone listens, and stopping sends what was said`() =
        runTest {
            every { recorder.start() } returns true
            every { recorder.stop() } returns heard()
            coEvery { chat.sendVoice(any(), any()) } returns SendResult.Delivered
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onMicTapped()
                assertEquals(VoiceState.Recording(0), awaitItem().voice)

                vm.onStopRecording()

                coVerify { chat.sendVoice(any(), match { it.mimeType == "audio/mp4" }) }
                assertEquals(VoiceState.Idle, vm.uiState.value.voice)
                assertEquals(null, vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a stray tap is not sent`() =
        runTest {
            every { recorder.start() } returns true
            every { recorder.stop() } returns heard(millis = 200)
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onMicTapped()
                vm.onStopRecording()

                coVerify(exactly = 0) { chat.sendVoice(any(), any()) }
                assertEquals(VoiceNotice.TooShort, vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a recording that cannot be sent says why`() =
        runTest {
            every { recorder.start() } returns true
            every { recorder.stop() } returns heard()
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                coEvery { chat.sendVoice(any(), any()) } returns SendResult.Retryable
                vm.onMicTapped()
                vm.onStopRecording()
                assertEquals(VoiceNotice.NoConnection, vm.uiState.value.notice)

                coEvery { chat.sendVoice(any(), any()) } returns SendResult.Rejected
                vm.onMicTapped()
                vm.onStopRecording()
                assertEquals(VoiceNotice.Failed, vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `stop sends the backend's task id, and a stop that did not go through is said`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                coEvery { chat.stopTask("task-1") } returns SendResult.Delivered
                vm.onStopTask("task-1")
                coVerify { chat.stopTask("task-1") }
                assertNull(vm.uiState.value.notice)

                coEvery { chat.stopTask("task-1") } returns SendResult.Retryable
                vm.onStopTask("task-1")
                assertEquals(VoiceNotice.StopFailed, vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a microphone that cannot start, or a refused permission, is reported`() =
        runTest {
            every { recorder.start() } returns false
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onMicTapped()
                assertEquals(VoiceNotice.MicUnavailable, vm.uiState.value.notice)
                assertEquals(VoiceState.Idle, vm.uiState.value.voice)

                vm.onPermissionDenied()
                assertEquals(VoiceNotice.PermissionDenied, vm.uiState.value.notice)
                // Typing clears the message.
                vm.onInputChanged("x")
                assertEquals(null, vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `cancelling throws the recording away`() =
        runTest {
            every { recorder.start() } returns true
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onMicTapped()
                vm.onCancelRecording()

                verify { recorder.cancel() }
                coVerify(exactly = 0) { chat.sendVoice(any(), any()) }
                assertEquals(VoiceState.Idle, vm.uiState.value.voice)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a recording that reaches the limit is sent by itself`() =
        runTest {
            every { recorder.start() } returns true
            every { recorder.stop() } returns heard(millis = 29_000)
            coEvery { chat.sendVoice(any(), any()) } returns SendResult.Delivered
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onMicTapped()
                testScheduler.advanceTimeBy(30_000)
                testScheduler.runCurrent()

                coVerify(exactly = 1) { chat.sendVoice(any(), any()) }
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the user is asked about the location until they have answered once`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                assertFalse(vm.uiState.value.locationExplained)

                vm.onLocationExplained()

                assertTrue(vm.uiState.value.locationExplained)
                coVerify { location.markExplained() }
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `Pambi stops talking when the user starts to speak or sends something`() =
        runTest {
            every { recorder.start() } returns true
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onMicTapped()
                verify(exactly = 1) { chat.stopSpeaking() }

                vm.onCancelRecording()
                vm.onInputChanged("hello")
                vm.onSend()
                verify(exactly = 2) { chat.stopSpeaking() }
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a chat reads and writes only its own conversation, and is the one that is spoken`() =
        runTest {
            coEvery { chat.sendVoice(any(), any()) } returns SendResult.Delivered
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-b")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onInputChanged("hello")
                vm.onSend()
                cancelAndIgnoreRemainingEvents()
            }

            verify { chat.messages("chat-b") }
            verify { chat.setActiveChat("chat-b") }
            coVerify { chat.send("chat-b", "hello") }
        }

    @Test
    fun `a chat opened without an id is the original conversation`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }

            verify { chat.messages("default") }
        }

    @Test
    fun `steps become an activity under the request, which the user can shut, and which shuts itself when done`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                messages.value = listOf(ChatMessage("u1", Sender.User, "order atta", SendState.Sent, 1))
                steps.value = listOf(step(1, StepKind.Open, StepStatus.Running, at = 10))
                var activity = expectMostRecentItem().items.last() as ChatItem.Activity
                assertTrue(activity.expanded)

                vm.onToggleActivity("t1", ActivityPhase.Working, expanded = true)
                activity = awaitItem().items.last() as ChatItem.Activity
                assertFalse(activity.expanded)

                vm.onToggleActivity("t1", ActivityPhase.Working, expanded = false)
                assertTrue((awaitItem().items.last() as ChatItem.Activity).expanded)

                steps.value = steps.value + step(2, StepKind.Done, at = 20)
                activity = awaitItem().items.filterIsInstance<ChatItem.Activity>().single()
                assertEquals(ActivityPhase.Done, activity.activity.phase)
                assertFalse(activity.expanded)
            }
        }

    @Test
    fun `a task in the chat with no steps on the phone is rebuilt from the backend`() =
        runTest {
            messages.value =
                listOf(ChatMessage("p1", Sender.Pambi, "Done", SendState.Sent, 1, taskRef = "task-9"))
            ChatViewModel(
                SavedStateHandle(mapOf("chatId" to "chat-a")),
                chat,
                recorder,
                location,
                EmergencyCheck(alerts),
                routines,
                securePages,
            )
            coVerify { chat.refreshActivity("task-9") }
        }

    @Test
    fun `emergency words show the card at once, on the phone, and the message is still sent`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.onInputChanged("ambulance bulao")

            vm.onSendRequested()
            assertEquals(EmergencyReason.Medical, alerts.current.value)
            vm.onSend()

            coVerify { chat.send("chat-a", "ambulance bulao") }
        }

    @Test
    fun `everyday messages raise no card`() =
        runTest {
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.onInputChanged("I accidentally ordered two pizzas")

            vm.onSendRequested()

            assertNull(alerts.current.value)
        }

    @Test
    fun `a weekly status check is a routine the user starts from the receipt`() =
        runTest {
            val receipt = GovReceipt(GovPortal.Cpgrams, "DARPG/E/2026/0004567", "https://pgportal.gov.in/Status")
            coEvery { routines.create(any(), any(), any(), any(), any()) } returns
                RoutinesResult.Success(mockk(relaxed = true))
            val vm =
                ChatViewModel(
                    SavedStateHandle(mapOf("chatId" to "chat-a")),
                    chat,
                    recorder,
                    location,
                    EmergencyCheck(alerts),
                    routines,
                    securePages,
                )
            vm.uiState.test {
                awaitItem()
                vm.onWeeklyCheck(receipt)
                vm.onWeeklyCheck(receipt) // a second tap does not make a second routine
                assertEquals(StatusCheck.Set, expectMostRecentItem().statusChecks["DARPG/E/2026/0004567"])
            }
            coVerify(exactly = 1) {
                routines.create(
                    "status-check-DARPG/E/2026/0004567",
                    "Grievance DARPG/E/2026/0004567",
                    match { it.contains("https://pgportal.gov.in/Status") && it.contains("Do not submit") },
                    RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), LocalTime.of(10, 0)),
                    true,
                )
            }
        }

    private fun vm() =
        ChatViewModel(
            SavedStateHandle(mapOf("chatId" to "chat-a")),
            chat,
            recorder,
            location,
            EmergencyCheck(alerts),
            routines,
            securePages,
        )

    @Test
    fun `a secure page link opens in the app, and a link the app may not open is refused`() =
        runTest {
            val link = mockk<SecureLink>()
            every { securePages.link("https://api.example.test/s/tok") } returns link
            every { securePages.link("http://evil.example/s/tok") } returns null
            val vm = vm()
            vm.uiState.test {
                awaitItem()
                vm.onOpenSecurePage("https://api.example.test/s/tok")
                assertEquals(OpenSecurePage(link, live = false), vm.uiState.value.securePage)

                vm.onSecurePageClosed()
                assertNull(vm.uiState.value.securePage)

                vm.onOpenSecurePage("http://evil.example/s/tok")
                assertNull(vm.uiState.value.securePage)
                assertEquals(VoiceNotice.SecurePageBlocked, vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `watch live asks for a fresh link on every tap and says so when there is none`() =
        runTest {
            val link = mockk<SecureLink>()
            coEvery { securePages.live("task-1") } returns LiveViewResult.Ready(link)
            val vm = vm()
            vm.uiState.test {
                awaitItem()
                vm.onWatchLive("task-1")
                assertEquals(OpenSecurePage(link, live = true), vm.uiState.value.securePage)
                assertNull(vm.uiState.value.liveOpening)
                vm.onSecurePageClosed()

                coEvery { securePages.live("task-1") } returns LiveViewResult.Unavailable
                vm.onWatchLive("task-1")
                assertNull(vm.uiState.value.securePage)
                assertEquals(VoiceNotice.LiveUnavailable, vm.uiState.value.notice)

                coEvery { securePages.live("task-1") } returns LiveViewResult.Offline
                vm.onWatchLive("task-1")
                assertEquals(VoiceNotice.NoConnection, vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
            coVerify(exactly = 3) { securePages.live("task-1") }
        }
}
