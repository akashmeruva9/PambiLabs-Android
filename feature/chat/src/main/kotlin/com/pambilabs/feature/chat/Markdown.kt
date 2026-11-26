package com.pambilabs.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** A block of Pambi's text: a paragraph, a heading, or a list item. */
@Immutable
internal sealed interface MdBlock {
    val spans: List<MdSpan>

    data class Paragraph(
        override val spans: List<MdSpan>,
    ) : MdBlock

    data class Heading(
        override val spans: List<MdSpan>,
    ) : MdBlock

    /** [marker] is "•" for a bullet, or the item's number ("1."). */
    data class Item(
        val marker: String,
        override val spans: List<MdSpan>,
    ) : MdBlock
}

@Immutable
internal sealed interface MdSpan {
    val text: String

    data class Plain(
        override val text: String,
    ) : MdSpan

    data class Bold(
        override val text: String,
    ) : MdSpan

    data class Italic(
        override val text: String,
    ) : MdSpan

    data class Code(
        override val text: String,
    ) : MdSpan

    /** Only web links are made tappable; anything else stays text. */
    data class Link(
        override val text: String,
        val url: String,
    ) : MdSpan
}

private val BULLET = Regex("""^\s*[-*•]\s+(.*)$""")
private val NUMBERED = Regex("""^\s*(\d{1,3})[.)]\s+(.*)$""")
private val HEADING = Regex("""^\s*#{1,6}\s+(.*)$""")
private val INLINE =
    Regex(
        """\*\*(.+?)\*\*|__(.+?)__|`([^`]+)`|\[([^\]]+)]\((https?://[^)\s]+)\)|(https?://[^\s)]+)|(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?!\w)|(?<!\w)_(?!\s)(.+?)(?<!\s)_(?!\w)""",
    )

/**
 * The small part of Markdown that a chat reply needs: paragraphs, headings, bullet and numbered lists, bold, italic,
 * inline code and web links. Anything else is shown as the plain text it is.
 */
internal fun parseMarkdown(text: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val paragraph = StringBuilder()

    fun flush() {
        if (paragraph.isNotBlank()) blocks += MdBlock.Paragraph(parseInline(paragraph.toString().trim()))
        paragraph.clear()
    }
    for (line in text.lines()) {
        val bullet = BULLET.matchEntire(line)
        val numbered = NUMBERED.matchEntire(line)
        val heading = HEADING.matchEntire(line)
        when {
            line.isBlank() -> {
                flush()
            }

            bullet != null -> {
                flush()
                blocks += MdBlock.Item("•", parseInline(bullet.groupValues[1]))
            }

            numbered != null -> {
                flush()
                blocks += MdBlock.Item(numbered.groupValues[1] + ".", parseInline(numbered.groupValues[2]))
            }

            heading != null -> {
                flush()
                blocks += MdBlock.Heading(parseInline(heading.groupValues[1]))
            }

            else -> {
                if (paragraph.isNotEmpty()) paragraph.append('\n')
                paragraph.append(line.trimEnd())
            }
        }
    }
    flush()
    return blocks
}

internal fun parseInline(text: String): List<MdSpan> {
    val spans = mutableListOf<MdSpan>()
    var at = 0
    for (match in INLINE.findAll(text)) {
        if (match.range.first > at) spans += MdSpan.Plain(text.substring(at, match.range.first))
        val g = match.groupValues
        spans +=
            when {
                g[1].isNotEmpty() -> MdSpan.Bold(g[1])
                g[2].isNotEmpty() -> MdSpan.Bold(g[2])
                g[3].isNotEmpty() -> MdSpan.Code(g[3])
                g[4].isNotEmpty() -> MdSpan.Link(g[4], g[5])
                g[6].isNotEmpty() -> MdSpan.Link(g[6], g[6])
                g[7].isNotEmpty() -> MdSpan.Italic(g[7])
                else -> MdSpan.Italic(g[8])
            }
        at = match.range.last + 1
    }
    if (at < text.length) spans += MdSpan.Plain(text.substring(at))
    return spans
}

private fun List<MdSpan>.annotated(
    linkColor: Color,
    codeBackground: Color,
): AnnotatedString =
    buildAnnotatedString {
        for (span in this@annotated) {
            when (span) {
                is MdSpan.Plain -> {
                    append(span.text)
                }

                is MdSpan.Bold -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(span.text) }
                }

                is MdSpan.Italic -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
                }

                is MdSpan.Code -> {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                        append(span.text)
                    }
                }

                is MdSpan.Link -> {
                    val style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                    pushLink(LinkAnnotation.Url(span.url, TextLinkStyles(style)))
                    append(span.text)
                    pop()
                }
            }
        }
    }

/** Pambi's reply, laid out as its paragraphs and lists. Links open in the browser (they are web links only). */
@Composable
internal fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val blocks = remember(text) { parseMarkdown(text) }
    val link = MaterialTheme.colorScheme.primary
    val code = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            val annotated = remember(block, link, code) { block.spans.annotated(link, code) }
            when (block) {
                is MdBlock.Paragraph -> {
                    Text(annotated, style = style, color = color)
                }

                is MdBlock.Heading -> {
                    Text(annotated, style = MaterialTheme.typography.titleMedium, color = color)
                }

                is MdBlock.Item -> {
                    Row {
                        Text(
                            block.marker,
                            style = style,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 20.dp).padding(end = 6.dp),
                        )
                        Text(annotated, style = style, color = color)
                    }
                }
            }
        }
    }
}
