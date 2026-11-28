package com.pambilabs.feature.bubble.settings

import android.content.Intent
import com.pambilabs.core.data.screen.BubblePrefs
import com.pambilabs.core.data.screen.ScreenError
import com.pambilabs.core.data.screen.ScreenHelpRepository
import com.pambilabs.core.data.screen.ScreenResult
import com.pambilabs.feature.bubble.BubbleBus
import com.pambilabs.feature.bubble.BubbleController
import com.pambilabs.feature.bubble.BubbleSystem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BubbleSettingsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private class Prefs : BubblePrefs {
        val on = MutableStateFlow(false)
        val consent = MutableStateFlow(false)
        override val enabled: Flow<Boolean> = on
        override val consentGiven: Flow<Boolean> = consent

        override suspend fun setEnabled(value: Boolean) {
            on.value = value
        }

        override suspend fun setConsentGiven(value: Boolean) {
            consent.value = value
        }
    }

    private class System(
        var overlay: Boolean = false,
    ) : BubbleSystem {
        var running = false

        override fun canDrawOverlays() = overlay

        override fun micAllowed() = true

        override fun needsXiaomiPopupSwitch() = true

        override fun startBubble() {
            if (overlay) running = true
        }

        override fun stopBubble() {
            running = false
        }

        override fun overlaySettingsIntent() = Intent()

        override fun xiaomiPermissionsIntent() = Intent()
    }

    private val prefs = Prefs()
    private val system = System()
    private val screens =
        mockk<ScreenHelpRepository> {
            coEvery { grantConsent() } returns ScreenResult.Success(Unit)
            coEvery { withdrawConsent() } returns ScreenResult.Success(Unit)
        }
    private val controller = BubbleController(prefs, screens, system, BubbleBus(), CoroutineScope(dispatcher))

    private fun vm() = BubbleSettingsViewModel(prefs, controller, system)

    @Test
    fun `nothing is on until the user reads the notice and taps Turn on`() {
        val vm = vm()
        assertEquals(BubbleStage.Notice, vm.state.value.stage)
        assertTrue(vm.state.value.showXiaomiStep)
        coVerify(exactly = 0) { screens.grantConsent() }
    }

    @Test
    fun `Turn on records consent, then asks for the overlay permission`() {
        val vm = vm()
        vm.onTurnOn()

        coVerify { screens.grantConsent() }
        assertEquals(BubbleStage.Setup, vm.state.value.stage)
        assertFalse(vm.state.value.overlayAllowed)
        assertFalse(system.running)
    }

    @Test
    fun `coming back with the overlay allowed shows the bubble without another tap`() {
        val vm = vm()
        vm.onTurnOn()
        system.overlay = true

        vm.refresh()

        assertTrue(system.running)
        assertEquals(BubbleStage.On, vm.state.value.stage)
    }

    @Test
    fun `with the overlay already allowed, Turn on shows the bubble at once`() {
        system.overlay = true
        val vm = vm()
        vm.onTurnOn()
        assertEquals(BubbleStage.On, vm.state.value.stage)
        assertTrue(system.running)
    }

    @Test
    fun `consent that could not be recorded keeps the notice, with a message`() {
        coEvery { screens.grantConsent() } returns ScreenResult.Failure(ScreenError.Network)
        val vm = vm()
        vm.onTurnOn()
        assertEquals(BubbleStage.Notice, vm.state.value.stage)
        assertTrue(vm.state.value.failed)
        assertFalse(vm.state.value.turningOn)
    }

    @Test
    fun `turning off stops the bubble and takes back the consent`() {
        system.overlay = true
        val vm = vm()
        vm.onTurnOn()

        vm.onTurnOff()

        assertFalse(system.running)
        coVerify { screens.withdrawConsent() }
        assertEquals(BubbleStage.Notice, vm.state.value.stage)
    }
}
