package com.pambilabs.core.data.task

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TaskModelsTest {
    private val approval =
        ApprovalRequest(
            approvalId = "a1",
            taskId = "t1",
            merchant = "Swiggy",
            items = listOf(ApprovalItem("Biryani", 1, 34_900), ApprovalItem("Delivery", 1, 4_000)),
            totalMinor = 38_900,
            address = "Home",
            etaMinutes = 32,
            cancellationNote = "Cancel free for 60 s",
        )

    @Test
    fun `approval survives a round trip through storage`() {
        val decoded = decodePrompt(TaskPrompt.Approval(approval).encode())

        assertEquals(TaskPrompt.Approval(approval), decoded)
    }

    @Test
    fun `choice and payment prompts round trip`() {
        val choice =
            TaskPrompt.Choice(
                "Which?",
                listOf(ChoiceOption("o1", "A", "sub", 100, 5), ChoiceOption("o2", "B", null, null, null)),
            )
        val payment = TaskPrompt.Payment(PaymentRequest("upi://pay?pa=x@y", 100, "Shop"))

        assertEquals(choice, decodePrompt(choice.encode()))
        assertEquals(payment, decodePrompt(payment.encode()))
    }

    @Test
    fun `unknown or broken prompts decode to nothing instead of crashing`() {
        assertNull(decodePrompt("""{"kind":"hologram"}"""))
        assertNull(decodePrompt("not json"))
        assertNull(decodePrompt(null))
    }

    @Test
    fun `unknown fields from a newer backend are ignored`() {
        val raw = """{"kind":"choice","question":"Q","options":[],"somethingNew":42}"""
        assertEquals(TaskPrompt.Choice("Q", emptyList()), decodePrompt(raw))
    }

    @Test
    fun `signing payload is exactly what the backend verifies`() {
        val request = approval.copy(approvalId = "appr-1", quoteHash = "3b1c9a0d")

        // Same bytes as the backend's approval_message(): no trailing line feed.
        assertEquals("pambi-approval-v1\nappr-1\napprove\n3b1c9a0d", String(request.signingPayload(), Charsets.UTF_8))
    }

    @Test
    fun `a signature is tied to the approval and its quote`() {
        val original = approval.copy(quoteHash = "h1").signingPayload().toList()

        assertNotEquals(original, approval.copy(quoteHash = "h2").signingPayload().toList())
        assertNotEquals(original, approval.copy(quoteHash = "h1", approvalId = "other").signingPayload().toList())
    }

    @Test
    fun `quote hash and payment note survive storage`() {
        val request = approval.copy(quoteHash = "h1", paymentNote = "Cash on delivery")

        assertEquals(TaskPrompt.Approval(request), decodePrompt(TaskPrompt.Approval(request).encode()))
    }
}
