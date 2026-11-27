package com.pambilabs.feature.family

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.family.AlertKind
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyEvent
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.HelpRequest
import com.pambilabs.core.data.family.HelpState
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.ScamType
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.voice.Recording
import com.pambilabs.core.data.voice.VoiceRecorder
import com.pambilabs.feature.family.helper.AddParentPhase
import com.pambilabs.feature.family.helper.AddParentViewModel
import com.pambilabs.feature.family.helper.FamilyHubViewModel
import com.pambilabs.feature.family.helper.ParentDetailViewModel
import com.pambilabs.feature.family.helper.SuggestDraft
import com.pambilabs.feature.family.helper.SuggestKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
class HelperViewModelsTest {
    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val family = FakeFamily()
    private val events = FamilyEvents()

    private fun alert(
        id: String,
        linkId: String = "fam-1",
        seen: Boolean = false,
    ) = FamilyAlert(id, linkId, AlertKind.Scam, ScamType.Call, null, null, NOW, seen)

    @Test
    fun `the family list shows parents active first, with unseen alerts counted per parent`() {
        family.links =
            FamilyResult.Success(
                listOf(
                    link(id = "fam-ended", role = LinkRole.Helper, state = LinkState.Ended, name = "Nani"),
                    link(id = "fam-wait", role = LinkRole.Helper, state = LinkState.Pending, name = "Amma"),
                    link(id = "fam-1", role = LinkRole.Helper, name = "Papa"),
                    link(id = "fam-me", role = LinkRole.Owner, name = "Riya"),
                ),
            )
        family.alerts = FamilyResult.Success(listOf(alert("a1"), alert("a2"), alert("a3", seen = true)))
        val s = FamilyHubViewModel(family, events) { NOW }.uiState.value
        assertEquals(listOf("fam-1", "fam-wait", "fam-ended"), s.parents.map { it.id })
        assertEquals(listOf("fam-me"), s.helpers.map { it.id })
        assertEquals(mapOf("fam-1" to 2), s.unseen)
    }

    @Test
    fun `a family event refreshes the list`() {
        val vm = FamilyHubViewModel(family, events) { NOW }
        val before = family.calls.count { it == "links" }
        events.emit(FamilyEvent("link", "fam-1", null))
        assertEquals(before + 1, family.calls.count { it == "links" })
        assertTrue(
            vm.uiState.value.parents
                .isEmpty(),
        )
    }

    private val recorder =
        object : VoiceRecorder {
            override fun start() = true

            override fun stop() = Recording(ByteArray(42), "audio/mp4", 3_000)

            override fun cancel() = Unit
        }

    private fun detail(scopes: Set<String> = FamilyScopes.DEFAULTS + FamilyScopes.SOS): ParentDetailViewModel {
        family.linkResult = FamilyResult.Success(link(role = LinkRole.Helper, name = "Papa", scopes = scopes))
        return ParentDetailViewModel(SavedStateHandle(mapOf("linkId" to "fam-1")), family, events, recorder)
    }

    @Test
    fun `the parent page loads what is shared, and marks new alerts seen`() {
        family.alerts = FamilyResult.Success(listOf(alert("a1"), alert("a2", seen = true)))
        family.routines =
            FamilyResult.Success(
                listOf(
                    Routine(
                        "r1",
                        "Recharge",
                        "Recharge Jio",
                        RoutineSchedule.Monthly(1, LocalTime.NOON),
                        true,
                        "",
                        null,
                        null,
                        null,
                    ),
                ),
            )
        val vm = detail()
        val s = vm.uiState.value
        assertTrue("digest" in family.calls)
        assertTrue("seen:a1" in family.calls)
        assertFalse("seen:a2" in family.calls)
        assertEquals(2, s.alerts.size)
        assertEquals(1, s.routines.size)
        assertTrue(FamilyScopes.TASK_DETAILS in s.askable)
    }

    @Test
    fun `without the digest or suggest scope those parts are not asked for`() {
        detail(scopes = setOf(FamilyScopes.ALERTS_HELP, FamilyScopes.SOS))
        assertFalse("digest" in family.calls)
        assertFalse("proposalsOn" in family.calls)
        assertFalse("routines" in family.calls)
    }

    @Test
    fun `a reply is sent as typed, then the box clears`() {
        family.helpRequests =
            FamilyResult.Success(
                listOf(HelpRequest("fhp-1", "fam-1", "Papa", "Should I pay?", "t1", HelpState.Open, NOW, emptyList())),
            )
        val vm = detail()
        vm.onReplyChanged("fhp-1", "  Yes, it's right  ")
        vm.onSendReply("fhp-1")
        assertTrue("reply:fhp-1:Yes, it's right" in family.calls)
        assertNull(vm.uiState.value.replyDrafts["fhp-1"])
        assertEquals(text(R.string.parent_reply_sent, "Papa"), vm.uiState.value.notice)
    }

    @Test
    fun `a spoken reply is recorded on one tap, sent on the next, and the heard words shown`() {
        val vm = detail()
        vm.onRecordTap("fhp-1")
        assertEquals("fhp-1", vm.uiState.value.recordingFor)
        vm.onRecordTap("fhp-1")
        assertTrue("replyVoice:fhp-1:42" in family.calls)
        assertEquals(text(R.string.parent_voice_sent_words, "Papa", "Yes Papa, pay it"), vm.uiState.value.notice)
    }

    @Test
    fun `a suggestion carries its schedule, just once is a one-off job`() {
        val vm = detail()
        vm.onOpenSuggest()
        val weekly =
            SuggestDraft(
                title = "Milk",
                prompt = "Order 2 litres of milk",
                kind = SuggestKind.Weekly,
                day = DayOfWeek.THURSDAY,
            )
        vm.onSuggestChanged(weekly)
        vm.onSendSuggest()
        assertEquals(
            listOf(
                "fam-1",
                "Milk",
                "Order 2 litres of milk",
                RoutineSchedule.Weekly(setOf(DayOfWeek.THURSDAY), LocalTime.of(10, 0)),
            ),
            family.lastSuggest,
        )
        assertNull(vm.uiState.value.suggest)

        vm.onOpenSuggest()
        vm.onSuggestChanged(
            SuggestDraft(title = "Eye check-up", prompt = "Book an eye check-up", kind = SuggestKind.JustOnce),
        )
        vm.onSendSuggest()
        assertNull(family.lastSuggest!![3])
    }

    @Test
    fun `an empty suggestion cannot be sent`() {
        val vm = detail()
        vm.onOpenSuggest()
        vm.onSuggestChanged(SuggestDraft(title = "", prompt = "ab"))
        vm.onSendSuggest()
        assertNull(family.lastSuggest)
    }

    @Test
    fun `asking for more, pausing a routine and leaving`() {
        family.routines =
            FamilyResult.Success(
                listOf(Routine("r1", "Recharge", "x", RoutineSchedule.Manual, true, "", null, null, null)),
            )
        val vm = detail()
        vm.onAskForMore(FamilyScopes.TASK_DETAILS)
        assertTrue(FamilyScopes.TASK_DETAILS in vm.uiState.value.requested)
        vm.onRoutineEnabled("r1", false)
        assertFalse(
            vm.uiState.value.routines
                .single()
                .enabled,
        )
        vm.onLeave()
        vm.onLeaveConfirmed()
        assertTrue("end:fam-1:false" in family.calls)
        assertTrue(vm.uiState.value.left)
    }

    @Test
    fun `add a parent shows an invite after the notice, rotates it, and notices the link`() {
        // A scheduler driven by hand: the screen's rotate and watch loops run for as long as it is open.
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        Dispatchers.setMain(dispatcher)
        val vm = AddParentViewModel(family, events, { NOW }, CoroutineScope(dispatcher))
        assertEquals(AddParentPhase.Terms, vm.uiState.value.phase)
        vm.onAgree()
        scheduler.runCurrent()
        assertEquals(AddParentPhase.Showing, vm.uiState.value.phase)
        assertEquals(
            "48213907",
            vm.uiState.value.invite
                ?.code,
        )

        scheduler.advanceTimeBy(121_000)
        scheduler.runCurrent()
        assertTrue("rotate:fin-1" in family.calls)

        family.links =
            FamilyResult.Success(listOf(link(id = "fam-new", role = LinkRole.Helper, state = LinkState.Pending)))
        events.emit(FamilyEvent("link", "fam-new", null))
        scheduler.runCurrent()
        assertEquals(AddParentPhase.Linked, vm.uiState.value.phase)
        assertEquals(
            "fam-new",
            vm.uiState.value.linked
                ?.id,
        )
    }
}
