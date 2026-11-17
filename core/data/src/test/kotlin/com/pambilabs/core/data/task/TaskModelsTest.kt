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
    fun `signing payload is stable and covers everything the user saw`() {
        val payload = String(approval.signingPayload(), Charsets.UTF_8)

        assertEquals(payload, String(approval.signingPayload(), Charsets.UTF_8))
        listOf(
            "a1",
            "t1",
            "Swiggy",
            "Biryani|1|34900",
            "Delivery|1|4000",
            "total=38900",
            "currency=INR",
            "address=Home",
        ).forEach { assert(it in payload) { "payload is missing $it" } }
    }

    @Test
    fun `changing the amount or merchant changes what is signed`() {
        val original = approval.signingPayload()

        assertNotEquals(original.toList(), approval.copy(totalMinor = 1).signingPayload().toList())
        assertNotEquals(original.toList(), approval.copy(merchant = "Zomato").signingPayload().toList())
        assertNotEquals(original.toList(), approval.copy(address = "Elsewhere").signingPayload().toList())
    }
}
