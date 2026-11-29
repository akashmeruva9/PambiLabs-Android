package com.pambilabs.feature.scam

import com.pambilabs.core.data.scam.ScamAudio
import com.pambilabs.core.data.scam.ScamError
import com.pambilabs.core.data.scam.ScamImage
import com.pambilabs.core.data.scam.ScamMedium
import com.pambilabs.core.data.scam.ScamReportError
import com.pambilabs.core.data.scam.ScamReportPortal
import com.pambilabs.core.data.scam.ScamReportRequest
import com.pambilabs.core.data.scam.ScamReportResult
import com.pambilabs.core.data.scam.ScamReportStarted
import com.pambilabs.core.data.scam.ScamRepository
import com.pambilabs.core.data.scam.ScamResult
import com.pambilabs.core.data.scam.ScamSource
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.core.data.voice.SpeakReplies
import com.pambilabs.core.i18n.LocaleManager
import com.pambilabs.core.i18n.SupportedLanguage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class ScamViewModelTest {
    private val repository = mockk<ScamRepository>()
    private val player = mockk<AudioPlayer>(relaxed = true)
    private val speak = mockk<SpeakReplies>()
    private val locales = mockk<LocaleManager>()
    private val image = ScamImage("image/jpeg", byteArrayOf(1, 2))
    private var readImage: ScamImage? = image

    private fun viewModel() = ScamViewModel(repository, ScamImageReader { readImage }, player, speak, locales)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { speak.isEnabled() } returns true
        every { locales.currentLanguage() } returns SupportedLanguage.HINDI
        coEvery { repository.audio(any()) } returns ScamAudio(byteArrayOf(9), "audio/mpeg")
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a pasted message is checked in the app's language and the summary plays once`() {
        val key = slot<String>()
        coEvery {
            repository.check(capture(key), "KYC update now", null, ScamSource.Manual, "hi", true)
        } returns ScamResult.Success(Samples.likely)
        val vm = viewModel()
        assertFalse(vm.uiState.value.canCheck)

        vm.onTextChanged("KYC update now")
        vm.onCheck()

        val state = vm.uiState.value
        assertEquals(ScamPhase.Result, state.phase)
        assertEquals(Samples.likely, state.check)
        assertTrue(key.captured.isNotBlank())
        coVerify(exactly = 1) { player.play(byteArrayOf(9), "audio/mpeg") }
        assertFalse(state.speaking)
    }

    @Test
    fun `with spoken replies off nothing plays until the user asks`() {
        coEvery { speak.isEnabled() } returns false
        coEvery { repository.check(any(), any(), any(), any(), any(), false) } returns
            ScamResult.Success(Samples.likely)
        val vm = viewModel()
        vm.onTextChanged("hello")
        vm.onCheck()
        coVerify(exactly = 0) { player.play(any(), any()) }

        vm.onListen()
        coVerify(exactly = 1) { player.play(any(), any()) }
    }

    @Test
    fun `a shared screenshot is read and checked at once, from the share sheet`() {
        coEvery { repository.check(any(), "", image, ScamSource.ShareSheet, any(), any()) } returns
            ScamResult.Success(Samples.suspicious)
        val vm = viewModel()

        vm.onShared(text = null, imageUri = "content://x/1")
        vm.onShared(text = "again", imageUri = null) // a second call (rotation) does nothing

        assertEquals(ScamPhase.Result, vm.uiState.value.phase)
        coVerify(exactly = 1) { repository.check(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `an unreadable shared screenshot says so instead of checking nothing`() {
        readImage = null
        val vm = viewModel()
        vm.onShared(text = null, imageUri = "content://x/1")
        assertEquals(ScamPhase.Failed, vm.uiState.value.phase)
        assertEquals(ScamError.BadImage, vm.uiState.value.error)
        coVerify(exactly = 0) { repository.check(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a retry after no answer reuses the key, a changed message gets a new one`() {
        val keys = mutableListOf<String>()
        coEvery { repository.check(capture(keys), any(), any(), any(), any(), any()) } returns
            ScamResult.Failure(ScamError.Network)
        val vm = viewModel()
        vm.onTextChanged("hi")
        vm.onCheck()
        assertEquals(ScamPhase.Failed, vm.uiState.value.phase)
        assertEquals(ScamError.Network, vm.uiState.value.error)
        assertEquals("hi", vm.uiState.value.text) // the message is still there

        vm.onRetry()
        vm.onEdit()
        vm.onTextChanged("hi there")
        vm.onCheck()

        assertEquals(keys[0], keys[1])
        assertNotEquals(keys[1], keys[2])
    }

    @Test
    fun `check another clears everything and stops the voice`() {
        coEvery { repository.check(any(), any(), any(), any(), any(), any()) } returns
            ScamResult.Success(Samples.likely)
        val vm = viewModel()
        vm.onTextChanged("x")
        vm.onImagePicked("content://y")
        assertEquals(image, vm.uiState.value.image)
        vm.onCheck()
        vm.onBlockGuide(true)
        assertTrue(vm.uiState.value.blockGuideOpen)

        vm.onCheckAnother()

        assertEquals(ScamUiState(), vm.uiState.value)
        assertNull(vm.uiState.value.check)
        io.mockk.verify { player.stop() }
    }

    @Test
    fun `a removed screenshot is not sent`() {
        val vm = viewModel()
        vm.onImagePicked("content://y")
        vm.onImageRemoved()
        assertNull(vm.uiState.value.image)
        assertFalse(vm.uiState.value.canCheck)
    }

    // --- Report it with Pambi ---

    private val longText = "SMS said my SBI YONO account will be blocked today and asked me to update PAN."

    private fun checked(): ScamViewModel {
        coEvery { repository.check(any(), any(), any(), any(), any(), any()) } returns
            ScamResult.Success(Samples.likely)
        val vm = viewModel()
        vm.onTextChanged("x")
        vm.onImagePicked("content://y")
        vm.onCheck()
        return vm
    }

    @Test
    fun `the sheet is pre-filled from the check, never the message, and needs the full number`() {
        val vm = checked()
        vm.onReportOpen(ScamReportPortal.Chakshu, longText)
        val d = vm.uiState.value.report!!
        assertEquals(ScamReportPortal.Chakshu, d.portal)
        assertEquals("https://sbi-kyc-update.in", d.link) // the found link made real again
        assertEquals("", d.sender) // masked by the check: the user types it
        assertEquals(LocalDate.now(), d.receivedOn)
        assertTrue(d.canAttach)
        assertFalse(d.attach) // never pre-ticked
        assertFalse(d.canStart)

        vm.onReportChange { it.copy(sender = "+91 90000 00001") }
        assertTrue(
            vm.uiState.value.report!!
                .canStart,
        )
        vm.onReportChange { it.copy(receivedOn = LocalDate.now().minusDays(31)) }
        assertFalse(
            vm.uiState.value.report!!
                .canStart,
        ) // Chakshu: the last 30 days
    }

    @Test
    fun `the bubble's Report scam opens the check and then its report sheet, and starts nothing by itself`() {
        coEvery { repository.recent("scm-7") } returns ScamResult.Success(Samples.likely)
        val vm = viewModel()
        vm.onOpenCheck("scm-7")
        vm.onOpenCheck("scm-7") // once only, even if the screen is drawn again
        coVerify(exactly = 1) { repository.recent("scm-7") }
        assertEquals(ScamPhase.Result, vm.uiState.value.phase)
        assertTrue(vm.uiState.value.reportWhenReady)
        vm.onReportOpen(ScamReportPortal.Chakshu, longText)
        assertFalse(vm.uiState.value.reportWhenReady)
        assertFalse(
            vm.uiState.value.report!!
                .canStart,
            "the user still types the number and confirms",
        )
        coVerify(exactly = 0) { repository.report(any(), any(), any(), any()) }
    }

    @Test
    fun `a check that is gone says so instead of opening a sheet`() {
        coEvery { repository.recent("scm-old") } returns ScamResult.Failure(ScamError.Server)
        val vm = viewModel()
        vm.onOpenCheck("scm-old")
        assertEquals(ScamPhase.Failed, vm.uiState.value.phase)
        assertFalse(vm.uiState.value.reportWhenReady)
    }

    @Test
    fun `money lost turns the report into the complaint text`() {
        val vm = checked()
        vm.onReportOpen(ScamReportPortal.NcrpSuspect, longText)
        vm.onReportChange { it.copy(link = "https://a.example", moneyLost = true) }
        val d = vm.uiState.value.report!!
        assertEquals(ScamReportPortal.NcrpComplaint, d.portal)
        assertFalse(d.canStart) // 200 characters at least
        vm.onReportChange { it.copy(description = "x".repeat(210)) }
        assertTrue(
            vm.uiState.value.report!!
                .canStart,
        )
    }

    @Test
    fun `starting sends what the user confirmed and opens the report's chat`() {
        val vm = checked()
        val req = slot<ScamReportRequest>()
        val key = slot<String>()
        coEvery { repository.report(capture(key), "scm-1", capture(req), image) } returns
            ScamReportResult.Started(ScamReportStarted("chat-9", assisted = true, call1930First = false))
        vm.onReportOpen(ScamReportPortal.Chakshu, longText)
        vm.onReportChange { it.copy(sender = "+91 90000 00001", attach = true) }

        vm.onReportStart()

        assertEquals("chat-9", vm.uiState.value.openChat)
        assertNull(vm.uiState.value.report)
        assertEquals("+91 90000 00001", req.captured.sender)
        assertEquals(LocalDate.now().toString(), req.captured.receivedOn)
        assertEquals(ScamMedium.Sms, req.captured.medium)
        vm.onReportChatOpened()
        assertNull(vm.uiState.value.openChat)
    }

    @Test
    fun `a report retried after no answer keeps its key, and errors stay on the sheet`() {
        val vm = checked()
        val keys = mutableListOf<String>()
        coEvery { repository.report(capture(keys), any(), any(), null) } returnsMany
            listOf(
                ScamReportResult.Failed(ScamReportError.Network),
                ScamReportResult.Failed(ScamReportError.CheckExpired),
            )
        vm.onReportOpen(ScamReportPortal.Chakshu, longText)
        vm.onReportChange { it.copy(sender = "9000000001") }
        vm.onReportStart()
        assertEquals(
            ScamReportError.Network,
            vm.uiState.value.report!!
                .error,
        )
        vm.onReportStart()
        assertEquals(keys[0], keys[1])
        assertEquals(
            ScamReportError.CheckExpired,
            vm.uiState.value.report!!
                .error,
        )
        assertFalse(
            vm.uiState.value.report!!
                .busy,
        )
        vm.onReportDismiss()
        assertNull(vm.uiState.value.report)
    }

    @Test
    fun `refang makes a defanged link real`() {
        assertEquals("https://a.b.in/x", refang("hxxps://a[.]b(.)in/x"))
        assertEquals("https://ok.in", refang("https://ok.in"))
    }
}
