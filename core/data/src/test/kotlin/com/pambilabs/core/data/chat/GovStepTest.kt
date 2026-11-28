package com.pambilabs.core.data.chat

import com.pambilabs.core.data.network.FormFieldDto
import com.pambilabs.core.data.network.StepDto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class GovStepTest {
    @Test
    fun `a form step carries its fields, with values only when filled`() {
        val step =
            StepDto(
                taskId = "t1",
                seq = 2,
                kind = "form",
                status = "running",
                portal = "cpgrams",
                complete = false,
                fields =
                    listOf(
                        FormFieldDto("government", required = true, filled = true, value = "state"),
                        FormFieldDto("pincode", required = true, filled = false, value = "ignored"),
                        FormFieldDto(null, filled = true, value = "no key"),
                    ),
            ).toStep { 0L }!!
        assertEquals(StepKind.Form, step.kind)
        assertEquals(
            GovForm(
                GovPortal.Cpgrams,
                complete = false,
                fields =
                    listOf(
                        GovFormField("government", required = true, filled = true, value = "state"),
                        GovFormField("pincode", required = true, filled = false, value = null),
                    ),
            ),
            step.form,
        )
        assertNull(step.receipt)
    }

    @Test
    fun `a receipt opens only the portal's own https status page`() {
        fun receipt(url: String) =
            StepDto(
                taskId = "t1",
                seq = 4,
                kind = "receipt",
                site = "pgportal.gov.in",
                portal = "cpgrams",
                reference = "DARPG/E/2026/0004567",
                statusUrl = url,
            ).toStep { 0L }!!.receipt!!

        assertEquals("https://pgportal.gov.in/Status", receipt("https://pgportal.gov.in/Status").statusUrl)
        assertNull(receipt("https://evil.example/Status").statusUrl)
        assertNull(receipt("http://pgportal.gov.in/Status").statusUrl)
        assertEquals("DARPG/E/2026/0004567", receipt("x").reference)
    }

    @Test
    fun `an unknown portal and a receipt with no number are tolerated`() {
        val form = StepDto(taskId = "t1", seq = 1, kind = "form", portal = "rti").toStep { 0L }!!
        assertEquals(GovPortal.Other, form.form?.portal)
        val bad = StepDto(taskId = "t1", seq = 2, kind = "receipt", reference = " ").toStep { 0L }!!
        assertNull(bad.receipt)
    }
}
