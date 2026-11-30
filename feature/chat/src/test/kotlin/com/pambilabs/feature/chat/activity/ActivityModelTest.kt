package com.pambilabs.feature.chat.activity

import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.GovForm
import com.pambilabs.core.data.chat.GovPortal
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.PickRule
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.SkipReason
import com.pambilabs.core.data.chat.StepKind
import com.pambilabs.core.data.chat.StepStatus
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.chat.TaskStep
import com.pambilabs.core.data.chat.WaitingFor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal fun step(
    seq: Int,
    kind: StepKind,
    status: StepStatus = StepStatus.Done,
    site: String? = null,
    task: String = "t1",
    at: Long = 1_000L * seq,
    price: String? = null,
    eta: Int? = null,
    text: String? = null,
    rule: PickRule? = null,
    reason: SkipReason? = null,
    waiting: WaitingFor? = null,
) = TaskStep(
    taskId = task,
    chatId = "c",
    seq = seq,
    kind = kind,
    status = status,
    atMillis = at,
    site = site,
    price = price,
    etaMinutes = eta,
    text = text,
    rule = rule,
    reason = reason,
    waiting = waiting,
)

class ActivityModelTest {
    @Test
    fun `a helper's reply is its own labelled item and does not answer the user's request`() {
        val messages =
            listOf(
                ChatMessage("u1", Sender.User, "Ask Riya if this is right", SendState.Sent, 1_000L),
                ChatMessage("h1", Sender.Helper, "Yes Papa, pay it", SendState.Sent, 2_000L, senderName = "Riya"),
            )
        val items = buildChatItems(messages, emptyList())
        val helper = items.filterIsInstance<ChatItem.Helper>().single()
        assertEquals("Riya", helper.name)
        assertEquals("Yes Papa, pay it", helper.text)
        assertTrue(items.none { it is ChatItem.Pambi }, "never shown as Pambi's words")
        assertTrue(messages.isAwaitingReply(), "Pambi still owes the user an answer")
    }

    @Test
    fun `a step sent again replaces the earlier one, by seq`() {
        val steps =
            listOf(
                step(1, StepKind.Open, StepStatus.Running, site = "blinkit.com"),
                step(2, StepKind.Thinking, text = "Looking"),
                step(1, StepKind.Open, StepStatus.Done, site = "blinkit.com"),
            )
        val merged = latestBySeq(steps)
        assertEquals(listOf(1, 2), merged.map { it.seq })
        assertEquals(StepStatus.Done, merged.first().status)
    }

    @Test
    fun `while working the latest step is current, and notes after it ride along`() {
        val activity =
            buildActivities(
                listOf(
                    step(1, StepKind.Plan),
                    step(2, StepKind.Open, StepStatus.Running, site = "zepto.com"),
                    step(3, StepKind.Thinking, text = "Zepto is loading slowly"),
                ),
            ).single()
        assertEquals(ActivityPhase.Working, activity.phase)
        assertEquals(2, activity.current?.seq)
        assertEquals("Zepto is loading slowly", activity.currentThought)
        assertEquals(listOf(1), activity.timeline.map { it.key })
        assertNull(activity.endedAtMillis)
    }

    @Test
    fun `runs of notes fold into one line, and unknown kinds without a place are hidden`() {
        val activity =
            buildActivities(
                listOf(
                    step(1, StepKind.Thinking, text = "a"),
                    step(2, StepKind.Thinking, text = "b"),
                    step(3, StepKind.Unknown),
                    step(4, StepKind.Unknown, site = "x.com"),
                    step(5, StepKind.Thinking, text = "c"),
                    step(6, StepKind.Done),
                ),
            ).single()
        assertEquals(ActivityPhase.Done, activity.phase)
        val timeline = activity.timeline
        assertEquals(3, timeline.size)
        assertEquals(listOf("a", "b"), (timeline[0] as TimelineEntry.Thoughts).notes)
        assertEquals(4, (timeline[1] as TimelineEntry.Step).step.seq)
        assertEquals(1, activity.stepCount)
        assertEquals(6_000L, activity.endedAtMillis)
    }

    @Test
    fun `phase follows the steps, and a final card state wins over steps that stopped`() {
        assertEquals(
            ActivityPhase.NeedsYou,
            buildActivities(listOf(step(1, StepKind.Wait, StepStatus.Running, waiting = WaitingFor.Approval)))
                .single()
                .phase,
        )
        assertEquals(
            ActivityPhase.Stopped,
            buildActivities(listOf(step(1, StepKind.Failed, StepStatus.Failed, reason = SkipReason.Cancelled)))
                .single()
                .phase,
        )
        assertEquals(
            ActivityPhase.Failed,
            buildActivities(listOf(step(1, StepKind.Failed, StepStatus.Failed))).single().phase,
        )
        // A click that missed is not the end of the task.
        assertEquals(
            ActivityPhase.Working,
            buildActivities(listOf(step(1, StepKind.Action, StepStatus.Failed, site = "a.com"))).single().phase,
        )
        assertEquals(
            ActivityPhase.Done,
            buildActivities(listOf(step(1, StepKind.Open, StepStatus.Running)), mapOf("t1" to TaskStatus.Done))
                .single()
                .phase,
        )
    }

    @Test
    fun `two or more options make a comparison, picked first, then by price, skipped last`() {
        val activity =
            buildActivities(
                listOf(
                    step(1, StepKind.Option, site = "zepto.com", price = "₹1,099", eta = 12),
                    step(2, StepKind.Option, site = "blinkit.com", price = "₹77", eta = 8),
                    step(3, StepKind.Option, site = "swiggy.com", price = "₹85", eta = 20),
                    step(4, StepKind.Skip, site = "zomato.com", reason = SkipReason.Unavailable),
                    step(5, StepKind.Decision, site = "swiggy.com", rule = PickRule.Balanced),
                ),
            ).single()
        assertEquals(
            listOf("swiggy.com", "blinkit.com", "zepto.com", "zomato.com"),
            activity.comparison.map { it.site },
        )
        assertTrue(activity.comparison.first().picked)
        assertEquals(PickRule.Balanced, activity.comparison.first().rule)
        assertEquals(SkipReason.Unavailable, activity.comparison.last().skipped)
        assertEquals(4, activity.places)

        val single = buildActivities(listOf(step(1, StepKind.Option, site = "a.com", price = "₹1"))).single()
        assertTrue(single.comparison.isEmpty())
    }

    @Test
    fun `one price with skipped places is still compared so the user sees every place that was tried`() {
        val activity =
            buildActivities(
                listOf(
                    step(1, StepKind.Skip, site = "swiggy.com", reason = SkipReason.Blocked),
                    step(2, StepKind.Option, site = "zepto.com", price = "₹93", eta = 10),
                    step(3, StepKind.Skip, site = "bigbasket.com", reason = SkipReason.Unavailable),
                    step(4, StepKind.Decision, site = "zepto.com", rule = PickRule.Cheapest),
                ),
            ).single()
        assertEquals(listOf("zepto.com", "swiggy.com", "bigbasket.com"), activity.comparison.map { it.site })
        assertTrue(activity.comparison.first().picked)

        val onlySkips =
            buildActivities(
                listOf(
                    step(1, StepKind.Skip, site = "swiggy.com", reason = SkipReason.Blocked),
                    step(2, StepKind.Skip, site = "bigbasket.com", reason = SkipReason.Unavailable),
                ),
            ).single()
        assertTrue(onlySkips.comparison.isEmpty())
    }

    @Test
    fun `prices are read from the merchant's text`() {
        assertEquals(1099.5, priceValue("₹1,099.50"))
        assertEquals(77.0, priceValue("Rs 77"))
        assertNull(priceValue("free"))
    }

    @Test
    fun `shut by default, and a user's choice holds only for that phase`() {
        val working = buildActivities(listOf(step(1, StepKind.Open, StepStatus.Running))).single()
        val done = buildActivities(listOf(step(1, StepKind.Open), step(2, StepKind.Done))).single()
        assertFalse(working.isExpanded(null))
        assertFalse(done.isExpanded(null))
        assertTrue(working.isExpanded(Toggle(ActivityPhase.Working, expanded = true)))
        val shutWhileWorking = Toggle(ActivityPhase.Working, expanded = false)
        assertFalse(working.isExpanded(shutWhileWorking))
        // Auto-collapses when done even after the user opened it while working.
        assertFalse(done.isExpanded(Toggle(ActivityPhase.Working, expanded = true)))
        assertTrue(done.isExpanded(Toggle(ActivityPhase.Done, expanded = true)))
    }

    private fun user(
        id: String,
        at: Long,
    ) = ChatMessage(id, Sender.User, "order atta", SendState.Sent, at)

    private fun pambi(
        id: String,
        at: Long,
        taskRef: String? = null,
        task: TaskCard? = null,
    ) = ChatMessage(id, Sender.Pambi, "Here you go", SendState.Sent, at, task = task, taskRef = taskRef)

    @Test
    fun `an activity sits under what the user asked, before Pambi's first reply after it started`() {
        val messages = listOf(user("u1", 500), pambi("p1", 5_000), user("u2", 6_000))
        val steps = listOf(step(1, StepKind.Plan, at = 1_000), step(2, StepKind.Done, at = 4_000))
        val keys = buildChatItems(messages, steps).map { it.key }
        assertEquals(listOf("time-500", "u1", "activity-t1", "p1", "u2", "typing"), keys)
        val reply = buildChatItems(messages, steps).filterIsInstance<ChatItem.Pambi>().single()
        assertEquals(ActivityPhase.Done, reply.outcome?.phase)
        assertFalse(reply.showMark, "the activity already starts Pambi's turn")
    }

    @Test
    fun `a live task with no reply yet goes last, and then there are no typing dots`() {
        val items = buildChatItems(listOf(user("u1", 500)), listOf(step(1, StepKind.Open, StepStatus.Running)))
        assertEquals(listOf("time-500", "u1", "activity-t1"), items.map { it.key })
        assertTrue(buildChatItems(listOf(user("u1", 500)), emptyList()).last() is ChatItem.Typing)
    }

    @Test
    fun `a reply matched to its task anchors the activity, and its card opens the task`() {
        val card = TaskCard("order atta", TaskStatus.NeedsYou, null)
        val messages = listOf(user("u1", 500), pambi("p1", 900, taskRef = "t1", task = card))
        val steps = listOf(step(1, StepKind.Wait, StepStatus.Running, at = 2_000, waiting = WaitingFor.Approval))
        val items = buildChatItems(messages, steps)
        assertEquals(listOf("time-500", "u1", "activity-t1", "p1"), items.map { it.key })
        val activity = items[2] as ChatItem.Activity
        assertEquals("p1", activity.ownerId)
        val reply = items[3] as ChatItem.Pambi
        assertTrue(reply.outcome!!.needsApproval)
        assertEquals("p1", reply.outcome!!.ownerId)
        assertNull(reply.legacyTask)
    }

    @Test
    fun `a task card with no steps stays a compact row`() {
        val card = TaskCard("order atta", TaskStatus.Done, null)
        val reply = buildChatItems(listOf(pambi("p1", 900, taskRef = "t9", task = card)), emptyList())
        assertEquals(card, (reply.last() as ChatItem.Pambi).legacyTask)
    }

    @Test
    fun `steps are fetched again for recent tasks with none, or that were still going`() {
        val messages =
            listOf(pambi("p1", 1, taskRef = "done"), pambi("p2", 2, taskRef = "going"), pambi("p3", 3, taskRef = "new"))
        val steps =
            listOf(
                step(1, StepKind.Done, task = "done"),
                step(1, StepKind.Open, StepStatus.Running, task = "going"),
            )
        assertEquals(listOf("going", "new"), tasksToRefresh(messages, steps))
    }

    @Test
    fun `a government form and its receipt are cards, not timeline lines`() {
        val form = GovForm(GovPortal.Cpgrams, complete = true, fields = emptyList())
        val receipt = GovReceipt(GovPortal.Cpgrams, "DARPG/E/2026/0004567", null)
        val steps =
            listOf(
                TaskStep("t1", "c", 1, StepKind.Plan, StepStatus.Done, 1L, sites = listOf("pgportal.gov.in")),
                TaskStep("t1", "c", 2, StepKind.Form, StepStatus.Done, 2L, form = form),
                TaskStep("t1", "c", 3, StepKind.Open, StepStatus.Done, 3L, site = "pgportal.gov.in"),
                TaskStep("t1", "c", 4, StepKind.Receipt, StepStatus.Done, 4L, receipt = receipt),
                TaskStep("t1", "c", 5, StepKind.Done, StepStatus.Done, 5L),
            )
        val a = buildActivities(steps).single()
        assertEquals(form, a.form)
        assertEquals(receipt, a.receipt)
        val kinds = a.timeline.mapNotNull { (it as? TimelineEntry.Step)?.step?.kind }
        assertEquals(listOf(StepKind.Plan, StepKind.Open), kinds)
    }

    @Test
    fun `amounts use Indian grouping`() {
        assertEquals("2,499", indianAmount("2499"))
        assertEquals("1,23,456", indianAmount("123456"))
        assertEquals("12,34,567.50", indianAmount("1234567.50"))
        assertEquals("999", indianAmount("999"))
        assertEquals("about 500", indianAmount("about 500"))
    }
}
