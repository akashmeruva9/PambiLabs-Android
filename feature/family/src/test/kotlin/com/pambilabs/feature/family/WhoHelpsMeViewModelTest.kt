package com.pambilabs.feature.family

import androidx.fragment.app.FragmentActivity
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.feature.family.owner.WhoHelpsMeViewModel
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WhoHelpsMeViewModelTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val family = FakeFamily()
    private val signer = mockk<FamilySigner>()
    private val prompt = SignPrompt(mockk<FragmentActivity>(relaxed = true), "Confirm", null)
    private val riya = link(scopeRequests = setOf(FamilyScopes.TASK_DETAILS))

    private fun vm(): WhoHelpsMeViewModel {
        family.links =
            FamilyResult.Success(
                listOf(
                    riya,
                    link(id = "fam-2", role = LinkRole.Helper, name = "Papa"),
                    link(id = "fam-3", state = LinkState.Ended),
                ),
            )
        return WhoHelpsMeViewModel(family, signer, FamilyEvents()) { NOW }
    }

    @Test
    fun `lists only the people who help me, and only live links`() {
        assertEquals(
            listOf("fam-1"),
            vm()
                .uiState.value.helpers
                .map { it.id },
        )
    }

    @Test
    fun `turning a scope off is sent at once, without a fingerprint`() {
        val vm = vm()
        vm.onToggle(riya, FamilyScopes.SUGGEST, false, prompt)
        assertTrue("narrow:fam-1:${(riya.scopes - FamilyScopes.SUGGEST).sorted()}" in family.calls)
        coVerify(exactly = 0) { signer.sign(any(), any()) }
    }

    @Test
    fun `turning a scope on signs the whole new list with verb scopes`() {
        val message = slot<ByteArray>()
        coEvery { signer.sign(any(), capture(message)) } returns SignOutcome.Signed("c2ln")
        val vm = vm()
        vm.onToggle(riya, FamilyScopes.INACTIVITY, true, prompt)
        assertEquals(
            "pambi-family-v1\nfam-1\nscopes\nalerts.help,alerts.scam,alerts.task_failed,digest,inactivity,suggest\nfo-1",
            message.captured.decodeToString(),
        )
        assertTrue(family.calls.any { it.startsWith("widen:fam-1") })
    }

    @Test
    fun `no fingerprint, no widening`() {
        coEvery { signer.sign(any(), any()) } returns SignOutcome.NotSigned(SignProblem.LockedOut)
        val vm = vm()
        vm.onAllowRequest(riya, FamilyScopes.TASK_DETAILS, prompt)
        assertTrue(family.calls.none { it.startsWith("widen") })
        assertEquals(text(R.string.family_sign_locked_out), vm.uiState.value.problem)
    }

    @Test
    fun `sos and not-yet scopes cannot be switched`() {
        val vm = vm()
        vm.onToggle(riya, FamilyScopes.SOS, false, prompt)
        vm.onToggle(riya, FamilyScopes.SHARE_ADDRESSES, true, prompt)
        assertTrue(family.calls.none { it.startsWith("narrow") || it.startsWith("widen") })
    }

    @Test
    fun `ignoring a request hides it here without telling anyone`() {
        val vm = vm()
        assertEquals(listOf(FamilyScopes.TASK_DETAILS), vm.uiState.value.requestsFor(riya))
        vm.onIgnoreRequest(riya, FamilyScopes.TASK_DETAILS)
        assertTrue(
            vm.uiState.value
                .requestsFor(riya)
                .isEmpty(),
        )
        assertTrue(family.calls.none { it.startsWith("narrow") || it.startsWith("widen") })
    }

    @Test
    fun `removing is quiet by default, and tells only when ticked`() {
        val vm = vm()
        vm.onAskRemove(riya)
        vm.onRemoveConfirmed()
        assertTrue("end:fam-1:false" in family.calls)
        assertTrue(
            vm.uiState.value.helpers
                .isEmpty(),
        )

        val again = vm()
        again.onAskRemove(riya)
        again.onTellHelperChanged(true)
        again.onRemoveConfirmed()
        assertTrue("end:fam-1:true" in family.calls)
    }

    @Test
    fun `confirming a code link after the wait signs verb confirm`() {
        val message = slot<ByteArray>()
        coEvery { signer.sign(any(), capture(message)) } returns SignOutcome.Signed("c2ln")
        val cooling = link(state = LinkState.CoolingOff, method = "code", coolingUntil = NOW.minusSeconds(60))
        val vm = vm()
        vm.onConfirm(cooling, prompt)
        assertTrue(message.captured.decodeToString().startsWith("pambi-family-v1\nfam-1\nconfirm\n"))
        assertTrue("confirm:fam-1" in family.calls)
    }
}
