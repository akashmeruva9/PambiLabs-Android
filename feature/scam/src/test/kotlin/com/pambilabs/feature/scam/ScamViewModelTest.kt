package com.pambilabs.feature.scam

import com.pambilabs.core.data.scam.ScamAudio
import com.pambilabs.core.data.scam.ScamError
import com.pambilabs.core.data.scam.ScamImage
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
}
