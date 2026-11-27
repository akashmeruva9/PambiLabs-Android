package com.pambilabs.feature.family

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.feature.family.link.LinkSetupViewModel
import com.pambilabs.feature.family.link.SetupStep
import io.mockk.coEvery
import io.mockk.coVerify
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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LinkSetupViewModelTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val family = FakeFamily()
    private val signer = mockk<FamilySigner>()
    private val speaker = FakeSpeaker()
    private var inCall = false
    private val prompt = SignPrompt(mockk<FragmentActivity>(relaxed = true), "Confirm", null)
    private val good = "pambi-family-v1:fin-1:abcdefghijklmnop1234"

    private fun vm(startWithCode: Boolean = false) =
        LinkSetupViewModel(
            SavedStateHandle(mapOf("startWithCode" to startWithCode)),
            family,
            signer,
            speaker,
            CallCheck { inCall },
        )

    @Test
    fun `anything that is not a family QR is ignored and never sent`() {
        val vm = vm()
        vm.onScanned("upi://pay?pa=scammer@upi&am=5000")
        vm.onScanned("https://example.com")
        assertTrue(vm.uiState.value.scanNotFamily)
        assertEquals(SetupStep.Scan, vm.uiState.value.step)
        assertTrue(family.calls.none { it.startsWith("redeem") })
    }

    @Test
    fun `a family QR is redeemed once and opens consent with the documented defaults`() {
        val vm = vm()
        vm.onScanned(good)
        vm.onScanned(good)
        assertEquals(listOf("redeemQr:$good"), family.calls.filter { it.startsWith("redeem") })
        val s = vm.uiState.value
        assertEquals(SetupStep.Consent, s.step)
        assertEquals(FamilyScopes.DEFAULTS, s.scopes, "share_addresses (not built) is never pre-ticked")
    }

    @Test
    fun `accept signs exactly the scopes on screen with verb accept, then sends that signature`() {
        val message = slot<ByteArray>()
        coEvery { signer.sign(any(), capture(message)) } returns SignOutcome.Signed("c2ln")
        val vm = vm()
        vm.onScanned(good)
        vm.onToggleScope(FamilyScopes.SUGGEST, false)
        vm.onToggleScope(FamilyScopes.TASK_DETAILS, true)
        vm.onToggleScope(FamilyScopes.SOS, false)
        vm.onAccept(prompt)

        assertEquals(
            "pambi-family-v1\nfam-1\naccept\nalerts.help,alerts.scam,alerts.task_failed,digest,task_details\nfo-1",
            message.captured.decodeToString(),
        )
        val (linkId, scopes, version, signature) = family.signedCall!!
        assertEquals("fam-1", linkId)
        assertEquals(setOf("alerts.help", "alerts.scam", "alerts.task_failed", "digest", "task_details"), scopes)
        assertEquals("fo-1", version)
        assertEquals("c2ln", signature)
        assertEquals(SetupStep.Done, vm.uiState.value.step)
    }

    @Test
    fun `a cancelled fingerprint sends nothing and stays on consent`() {
        coEvery { signer.sign(any(), any()) } returns SignOutcome.NotSigned(SignProblem.Cancelled)
        val vm = vm()
        vm.onScanned(good)
        vm.onAccept(prompt)
        assertEquals(SetupStep.Consent, vm.uiState.value.step)
        assertTrue(family.calls.none { it.startsWith("accept") })
    }

    @Test
    fun `a refused signature shows why, and nothing is linked`() {
        coEvery { signer.sign(any(), any()) } returns SignOutcome.Signed("c2ln")
        family.linkResult = FamilyResult.Failure(FamilyError.BadSignature)
        val vm = vm()
        vm.onScanned(good)
        vm.onAccept(prompt)
        assertEquals(SetupStep.Consent, vm.uiState.value.step)
        assertEquals(text(R.string.family_error_bad_signature), vm.uiState.value.problem)
    }

    @Test
    fun `the code box stays shut while the owner says they are on a call or the phone is in one`() {
        val vm = vm(startWithCode = true)
        assertEquals(SetupStep.CodeWarning, vm.uiState.value.step)

        vm.onCallAnswer(saidOnCall = true)
        assertTrue(vm.uiState.value.onCall)
        assertEquals(SetupStep.CodeWarning, vm.uiState.value.step)

        inCall = true
        vm.onCallAnswer(saidOnCall = false)
        assertEquals(SetupStep.CodeWarning, vm.uiState.value.step, "the phone's own call state wins")

        inCall = false
        vm.onCallAnswer(saidOnCall = false)
        assertEquals(SetupStep.CodeEntry, vm.uiState.value.step)
    }

    @Test
    fun `a code is sent only when it is 8 digits, and a call starting meanwhile stops it`() {
        val vm = vm(startWithCode = true)
        vm.onCallAnswer(false)
        vm.onCodeChanged("4821 39")
        assertFalse(vm.uiState.value.canSubmitCode)
        vm.onCodeChanged("4821-3907xyz")
        assertEquals("48213907", vm.uiState.value.code)

        inCall = true
        vm.onSubmitCode()
        assertEquals(SetupStep.CodeWarning, vm.uiState.value.step)
        assertTrue(family.calls.none { it.startsWith("redeem") })

        inCall = false
        vm.onCallAnswer(false)
        vm.onCodeChanged("48213907")
        vm.onSubmitCode()
        assertTrue("redeemCode:48213907" in family.calls)
        assertEquals(SetupStep.Consent, vm.uiState.value.step)
    }

    @Test
    fun `a wrong code shows the wait from Retry-After and clears the box`() {
        family.redeem = FamilyResult.Failure(FamilyError.TooManyAttempts(1800))
        val vm = vm(startWithCode = true)
        vm.onCallAnswer(false)
        vm.onCodeChanged("48213907")
        vm.onSubmitCode()
        assertEquals(SetupStep.CodeEntry, vm.uiState.value.step)
        assertEquals("", vm.uiState.value.code)
        assertEquals(plural(R.plurals.family_error_too_many_attempts_minutes, 30, 30), vm.uiState.value.problem)
    }

    @Test
    fun `saying no declines the link quietly`() {
        val vm = vm()
        vm.onScanned(good)
        vm.onDecline()
        assertTrue("decline:fam-1" in family.calls)
        assertTrue(vm.uiState.value.declined)
        coVerify(exactly = 0) { signer.sign(any(), any()) }
    }

    @Test
    fun `a code link that is accepted is cooling off`() {
        coEvery { signer.sign(any(), any()) } returns SignOutcome.Signed("c2ln")
        family.linkResult = FamilyResult.Success(link(state = LinkState.CoolingOff, method = "code"))
        val vm = vm()
        vm.onScanned(good)
        vm.onAccept(prompt)
        assertNotNull(vm.uiState.value.linked)
        assertEquals(
            LinkState.CoolingOff,
            vm.uiState.value.linked
                ?.state,
        )
    }
}
