package com.pambilabs.feature.chat

import com.pambilabs.feature.chat.activity.siteName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MarkdownTest {
    @Test
    fun `paragraphs, headings and lists are blocks`() {
        val blocks = parseMarkdown("## Your order\nAtta 5kg\nfrom Blinkit\n\n- one\n* two\n1. first\n2) second")
        assertEquals(MdBlock.Heading(listOf(MdSpan.Plain("Your order"))), blocks[0])
        assertEquals(MdBlock.Paragraph(listOf(MdSpan.Plain("Atta 5kg\nfrom Blinkit"))), blocks[1])
        assertEquals(listOf("•", "•", "1.", "2."), blocks.drop(2).map { (it as MdBlock.Item).marker })
    }

    @Test
    fun `bold, italic, code and web links are spans`() {
        assertEquals(
            listOf(
                MdSpan.Plain("Total "),
                MdSpan.Bold("₹77"),
                MdSpan.Plain(", "),
                MdSpan.Italic("about 8 min"),
                MdSpan.Plain(" via "),
                MdSpan.Link("Blinkit", "https://blinkit.com"),
                MdSpan.Plain(" code "),
                MdSpan.Code("SAVE10"),
            ),
            parseInline("Total **₹77**, *about 8 min* via [Blinkit](https://blinkit.com) code `SAVE10`"),
        )
        assertEquals(
            listOf(MdSpan.Plain("see "), MdSpan.Link("https://a.in/x", "https://a.in/x")),
            parseInline("see https://a.in/x"),
        )
    }

    @Test
    fun `anything else stays text`() {
        assertEquals(
            listOf(MdSpan.Plain("2 * 3 = 6 and [x](javascript:alert)")),
            parseInline("2 * 3 = 6 and [x](javascript:alert)"),
        )
        assertEquals(emptyList<MdBlock>(), parseMarkdown("  \n\n "))
    }

    @Test
    fun `sites are shown by their brand name`() {
        assertEquals("Blinkit", siteName("blinkit.com"))
        assertEquals("Swiggy", siteName("www.swiggy.com"))
        assertEquals("redBus", siteName("m.redbus.in"))
        assertEquals("Example", siteName("food.example.co.in"))
        assertEquals("Tata 1mg", siteName("1mg.com"))
    }
}
