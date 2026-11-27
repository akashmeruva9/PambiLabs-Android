package com.pambilabs.feature.family

import com.pambilabs.core.data.family.AlertKind
import com.pambilabs.core.data.family.DigestItem
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyTaskState
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.ScamType
import com.pambilabs.core.data.family.TaskCategory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

class FamilyTextTest {
    private val clock = { _: Instant -> "10:15 am" }

    private fun task(
        state: FamilyTaskState,
        since: Instant? = null,
        routine: Boolean = false,
        suggested: Boolean = false,
    ) = DigestItem.Task(
        TaskCategory.Recharge,
        state,
        NOW,
        since,
        routine,
        suggested,
        null,
        "paytm.com",
        "₹299",
        "Recharge my Jio",
    )

    @Test
    fun `a waiting task says since when, in the helper's words`() {
        val line =
            digestLine(
                task(FamilyTaskState.WaitingApproval, since = NOW, routine = true, suggested = true),
                "Papa",
                clock,
            )
        assertEquals(text(R.string.family_category_recharge), line.title)
        assertEquals(text(R.string.family_task_waiting_approval_since, "Papa", "10:15 am"), line.detail)
        assertEquals(LineTone.Attention, line.tone)
        assertEquals(listOf(text(R.string.family_tag_routine), text(R.string.family_tag_suggested_by_you)), line.tags)
        assertEquals("paytm.com · ₹299", line.siteAndTotal)
        assertEquals("Recharge my Jio", line.goal)
    }

    @Test
    fun `done and failed tasks read plainly`() {
        assertEquals(text(R.string.family_task_done), digestLine(task(FamilyTaskState.Succeeded), "Papa", clock).detail)
        assertEquals(LineTone.Warning, digestLine(task(FamilyTaskState.Failed), "Papa", clock).tone)
        assertEquals(
            text(R.string.family_task_unknown),
            digestLine(task(FamilyTaskState.Unknown), "Papa", clock).detail,
        )
    }

    @Test
    fun `scams, help and inactivity use counted words`() {
        assertEquals(
            plural(R.plurals.family_scam_calls, 2, 2),
            digestLine(DigestItem.Scam(ScamType.Call, 2), "Papa", clock).title,
        )
        assertEquals(
            plural(R.plurals.family_scam_sms, 1, 1),
            digestLine(DigestItem.Scam(ScamType.Sms, 1), "Papa", clock).title,
        )
        val help = digestLine(DigestItem.Help(3, 1), "Papa", clock)
        assertEquals(plural(R.plurals.family_digest_help, 3, "Papa", 3), help.title)
        assertEquals(plural(R.plurals.family_digest_help_unanswered, 2, 2), help.detail)
        assertEquals(
            text(R.string.family_digest_help_all_answered),
            digestLine(DigestItem.Help(1, 1), "Papa", clock).detail,
        )
        assertEquals(
            text(R.string.family_digest_inactive, "Papa"),
            digestLine(DigestItem.Inactive, "Papa", clock).title,
        )
    }

    @Test
    fun `alerts name the kind and the parent, never raw server text`() {
        val scam = FamilyAlert("a", "fam-1", AlertKind.Scam, ScamType.PaymentRequest, null, null, NOW, false)
        assertEquals(
            text(R.string.family_alert_scam, text(R.string.family_scam_type_payment_request), "Papa"),
            alertLine(scam, "Papa"),
        )
        val stuck = scam.copy(kind = AlertKind.StuckApproval, scamType = null, category = TaskCategory.Bill)
        assertEquals(
            text(R.string.family_alert_stuck_approval, "Papa", text(R.string.family_category_bill)),
            alertLine(stuck, "Papa"),
        )
        assertEquals(text(R.string.family_alert_sos, "Papa"), alertLine(scam.copy(kind = AlertKind.Sos), "Papa"))
    }

    @Test
    fun `the cooling-off chip counts whole days left`() {
        val cooling =
            link(
                role = LinkRole.Helper,
                state = LinkState.CoolingOff,
                coolingUntil =
                    NOW.plusSeconds(49 * 3600),
            )
        assertEquals(plural(R.plurals.family_chip_cooling_days, 3, "Papa", 3), linkChip(cooling, "Papa", NOW))
        assertEquals(
            text(R.string.family_chip_cooling, "Papa"),
            linkChip(cooling.copy(coolingUntil = null), "Papa", NOW),
        )
        assertEquals(
            text(R.string.family_chip_pending, "Papa"),
            linkChip(cooling.copy(state = LinkState.Pending), "Papa", NOW),
        )
        assertEquals(text(R.string.family_chip_ended), linkChip(cooling.copy(state = LinkState.Expired), "Papa", NOW))
    }

    @Test
    fun `scopes have a line each, and unknown ones none`() {
        assertEquals(text(R.string.family_scope_digest, "Riya"), scopeLine("digest", "Riya"))
        assertNull(scopeLine("x.future", "Riya"))
        assertEquals(text(R.string.family_error_too_many_attempts), FamilyError.TooManyAttempts(null).message())
    }

    @Test
    fun `the today summary counts done, waiting, scams and unanswered help`() {
        val summary =
            digestSummary(
                listOf(
                    task(FamilyTaskState.Succeeded),
                    task(FamilyTaskState.Succeeded),
                    task(FamilyTaskState.WaitingApproval),
                    task(FamilyTaskState.Failed),
                    DigestItem.Scam(ScamType.Call, 2),
                    DigestItem.Help(3, 1),
                    DigestItem.Inactive,
                ),
            )
        assertEquals(DigestSummary(done = 2, waiting = 1, failed = 1, scams = 2, helpOpen = 2), summary)
    }
}
