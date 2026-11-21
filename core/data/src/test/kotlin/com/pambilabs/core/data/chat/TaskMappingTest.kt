package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.ApprovalDto
import com.pambilabs.core.data.network.QuoteDto
import com.pambilabs.core.data.network.TaskDto
import com.pambilabs.core.data.network.WaitingDto
import com.pambilabs.core.data.task.TaskPrompt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class TaskMappingTest {
    private fun task(
        state: String,
        approval: ApprovalDto? = null,
    ) = TaskDto(
        id = "task-1",
        state = state,
        goal = "order my usual",
        waiting = WaitingDto(kind = if (approval != null) "approval" else "question"),
        approval = approval,
    )

    private fun approval(
        total: String = "₹299",
        hash: String = "h1",
        state: String = "pending",
    ) = ApprovalDto(
        id = "appr-1",
        hash = hash,
        state = state,
        host = "shop.example",
        quote =
            QuoteDto(
                title = "1 x Chicken Dum Biryani",
                seller = "Imperio Restaurant",
                total = total,
                details = "Deliver to: Home",
                payment = "Cash on delivery",
                cancellation = "",
            ),
    )

    @ParameterizedTest
    @CsvSource(
        "running,Working",
        "waiting_user,NeedsYou",
        "waiting_approval,NeedsYou",
        "succeeded,Done",
        "failed,Failed",
        "cancelled,Cancelled",
        "something_new,Unknown",
    )
    fun `backend states map to the app's statuses`(
        state: String,
        expected: String,
    ) {
        assertEquals(expected, task(state).status().name)
    }

    @Test
    fun `only finished tasks are ended`() {
        assertTrue(task("succeeded").isEnded() && task("failed").isEnded() && task("cancelled").isEnded())
        assertFalse(task("running").isEnded() || task("waiting_user").isEnded() || task("mystery").isEnded())
    }

    @Test
    fun `a pending approval becomes the approval prompt with the hash to sign`() {
        val prompt = task("waiting_approval", approval()).prompt("msg-1") as TaskPrompt.Approval

        val r = prompt.request
        assertEquals("appr-1", r.approvalId)
        assertEquals("h1", r.quoteHash)
        assertEquals("msg-1", r.taskId)
        assertEquals("Imperio Restaurant", r.merchant)
        assertEquals(29_900L, r.totalMinor)
        assertEquals("Deliver to: Home", r.address)
        assertEquals("Cash on delivery", r.paymentNote)
        assertNull(r.cancellationNote)
    }

    @Test
    fun `questions and code requests have no prompt of their own`() {
        assertNull(task("waiting_user").prompt("msg-1"))
    }

    @Test
    fun `an approval that is not open or has no hash is never offered`() {
        assertNull(task("waiting_approval", approval(state = "executed")).prompt("m"))
        assertNull(task("waiting_approval", approval(hash = "")).prompt("m"))
        assertNull(task("running", approval()).prompt("m"))
    }

    @Test
    fun `an amount the app cannot read exactly is never offered for signing`() {
        assertNull(task("waiting_approval", approval(total = "about 300")).prompt("m"))
        assertNull(task("waiting_approval", approval(total = "")).prompt("m"))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "₹299|29900",
            "₹1,299.50|129950",
            "₹1,23,456|12345600",
            "Rs. 299|29900",
            "INR 10.5|1050",
            "299|29900",
            "0.99|99",
        ],
    )
    fun `rupees read exactly as paise`(
        text: String,
        paise: Long,
    ) {
        assertEquals(paise, rupeesToPaise(text))
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = ["₹1.234", "$5", "₹", "abc", "₹-5", "₹1,2", "299 only", "₹1e3"])
    fun `anything else is not an amount`(text: String) {
        assertNull(rupeesToPaise(text))
    }
}
