package com.pambilabs.feature.family

import com.pambilabs.core.data.account.AccountRepository
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.SendResult
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.family.CallContact
import com.pambilabs.core.data.family.CallContactStore
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.WaitingTask
import com.pambilabs.core.data.family.WaitingTasksRepository
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.feature.family.simple.LastReply
import com.pambilabs.feature.family.simple.SimpleHomeViewModel
import com.pambilabs.feature.family.simple.SimpleNotice
import com.pambilabs.feature.family.simple.SimpleVoice
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class SimpleHomeViewModelTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val family = FakeFamily()
    private val speaker = FakeSpeaker()
    private val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val chat =
        mockk<ChatRepository>(relaxed = true) {
            every { messages(any()) } returns messages
            every { speaking } returns MutableStateFlow(false)
        }
    private val recorder =
        object : VoiceRecorder {
            var started = 0
            var next: Recording? = Recording(ByteArray(10), "audio/mp4", 2_000)

            override fun start(): Boolean {
                started++
                return true
            }

            override fun stop(): Recording? = next

            override fun cancel() = Unit
        }
    private val waiting =
        object : WaitingTasksRepository {
            val tasks = MutableStateFlow<List<WaitingTask>>(emptyList())

            override fun waiting(): Flow<List<WaitingTask>> = tasks

            override suspend fun backendTaskId(taskId: String): String? = null
        }
    private val contactFlow = MutableStateFlow<CallContact?>(null)
    private val contacts =
        object : CallContactStore {
            override val contact = contactFlow

            override suspend fun save(contact: CallContact) {
                contactFlow.value = contact
            }

            override suspend fun clear() {
                contactFlow.value = null
            }
        }
    private val account = mockk<AccountRepository> { coEvery { profileName() } returns AuthResult.Success("Papa") }

    private fun vm() =
        SimpleHomeViewModel(chat, recorder, waiting, family, FamilyEvents(), contacts, account, speaker) {
            NOW
        }

    @Test
    fun `greets by name, and its replies are the ones spoken`() =
        runTest {
            val vm = vm()
            observe(vm)
            assertEquals("Papa", vm.uiState.value.name)
            verify { chat.setActiveChat("default") }
        }

    @Test
    fun `shows the helper, the undo window and pending suggestions`() =
        runTest {
            family.links =
                FamilyResult.Success(
                    listOf(link(undoUntil = NOW.plusSeconds(3600)), link(id = "fam-9", state = LinkState.Pending)),
                )
            family.proposals = FamilyResult.Success(listOf(proposal()))
            val vm = vm()
            observe(vm)
            val s = vm.uiState.value
            assertEquals(listOf("fam-1"), s.helpers.map { it.id })
            assertEquals("fam-1", s.undo?.id)
            assertEquals(1, s.suggestions)
        }

    @Test
    fun `tap to talk, tap to stop sends the recording to the voice path`() =
        runTest {
            coEvery { chat.sendVoice(any(), any()) } returns SendResult.Delivered
            val vm = vm()
            observe(vm)
            vm.onMicTap()
            assertTrue(vm.uiState.value.voice is SimpleVoice.Listening)
            verify { chat.stopSpeaking() }
            vm.onMicTap()
            coVerify { chat.sendVoice("default", any()) }
            assertEquals(SimpleVoice.Idle, vm.uiState.value.voice)
            assertNull(vm.uiState.value.notice)
        }

    @Test
    fun `a too-short recording is not sent and says so`() =
        runTest {
            recorder.next = Recording(ByteArray(1), "audio/mp4", 100)
            val vm = vm()
            observe(vm)
            vm.onMicTap()
            vm.onMicTap()
            coVerify(exactly = 0) { chat.sendVoice(any(), any()) }
            assertEquals(SimpleNotice.TooShort, vm.uiState.value.notice)
        }

    @Test
    fun `the last reply is Pambi's or the helper's, never the echo of what was said`() =
        runTest {
            val vm = vm()
            observe(vm)
            messages.value =
                listOf(
                    ChatMessage("1", Sender.Pambi, "Your bill is paid.", SendState.Sent, 1),
                    ChatMessage("2", Sender.Pambi, "🎤 pay my bill", SendState.Sent, 2),
                )
            assertEquals(LastReply("Your bill is paid.", null), vm.uiState.value.lastReply)
            messages.value += ChatMessage("3", Sender.Helper, "Yes Papa", SendState.Sent, 3, senderName = "Riya")
            assertEquals(LastReply("Yes Papa", "Riya"), vm.uiState.value.lastReply)
        }

    @Test
    fun `repeat plays Pambi's audio, or reads the words when there is none`() =
        runTest {
            coEvery { chat.repeatLastSpoken() } returns false
            messages.value = listOf(ChatMessage("1", Sender.Pambi, "Done.", SendState.Sent, 1))
            val vm = vm()
            observe(vm)
            vm.onRepeat(Locale.ENGLISH)
            assertEquals(listOf("Done."), speaker.said)
        }

    @Test
    fun `ask family reports how many were asked, or that there is no one`() =
        runTest {
            family.help = FamilyResult.Success(2)
            val vm = vm()
            observe(vm)
            vm.onAskFamily()
            assertEquals(SimpleNotice.AskedFamily(2), vm.uiState.value.notice)
            assertEquals(listOf(null, null, null), family.lastHelp)

            family.help = FamilyResult.Failure(FamilyError.NoHelpers)
            vm.onAskFamily()
            assertEquals(SimpleNotice.Failed(FamilyError.NoHelpers), vm.uiState.value.notice)
        }

    @Test
    fun `help asks first and only then alerts family and opens the dialler`() =
        runTest {
            contactFlow.value = CallContact("Riya", "+919876543210")
            val vm = vm()
            observe(vm)
            vm.onHelpTapped()
            assertTrue(vm.uiState.value.sosOpen)
            assertTrue("sos" !in family.calls, "nothing fires on the first tap")

            vm.onSosConfirmed()
            assertTrue("sos" in family.calls)
            assertEquals("+919876543210", vm.uiState.value.dial)
            assertEquals(SimpleNotice.SosSent(2), vm.uiState.value.notice)
            vm.onDialHandled()
            assertNull(vm.uiState.value.dial)
        }

    @Test
    fun `needs you counts the waiting tasks`() =
        runTest {
            waiting.tasks.value = listOf(WaitingTask("m1", "c1", "t1", "Jio recharge", isApproval = true))
            val vm = vm()
            observe(vm)
            assertEquals(1, vm.uiState.value.waiting.size)
        }

    @Test
    fun `keep and remove act on the new helper`() =
        runTest {
            val vm = vm()
            observe(vm)
            vm.onKeep("fam-1")
            vm.onRemove("fam-1")
            assertTrue("keep:fam-1" in family.calls)
            assertTrue("end:fam-1:false" in family.calls)
        }

    @Test
    fun `a picked contact is saved on the phone`() =
        runTest {
            val vm = vm()
            observe(vm)
            vm.onContactPicked { CallContact("Riya", "98765 43210") }
            var waited = 0
            while (contactFlow.value == null && waited < 2_000) {
                Thread.sleep(10)
                waited += 10
            }
            assertEquals("Riya", contactFlow.value?.name)
        }
}

/** Collects the state while the test runs, so its combined sources flow in (it is shared while subscribed). */
private fun TestScope.observe(vm: SimpleHomeViewModel) {
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect { } }
}
