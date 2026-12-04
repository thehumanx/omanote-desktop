package com.iambishistha.omanote.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.Omanote

/** The Markdown the Guide and changelog use: headings, paragraphs, lists, quotes, code fences, rules. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Numbered(val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data object Rule : MdBlock
}

sealed interface Inline {
    data class Text(val text: String) : Inline
    data class Bold(val text: String) : Inline
    data class Italic(val text: String) : Inline
    data class Code(val text: String) : Inline
    data class Link(val text: String, val url: String) : Inline
}

private val BULLET = Regex("^\\s*[-*]\\s+(.*)$")
private val NUMBERED = Regex("^\\s*\\d+\\.\\s+(.*)$")
private val HEADING = Regex("^(#{1,6})\\s+(.*)$")

fun parseMarkdown(source: String): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    val lines = source.lines()
    var i = 0
    val para = mutableListOf<String>()
    fun flush() {
        if (para.isNotEmpty()) out += MdBlock.Paragraph(para.joinToString(" ") { it.trim() })
        para.clear()
    }
    while (i < lines.size) {
        val line = lines[i]
        val t = line.trim()
        when {
            t.isEmpty() || t.startsWith("<!--") -> { flush(); i++ }
            t.startsWith("```") -> {
                flush()
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) code += lines[i++]
                i++
                out += MdBlock.Code(code.joinToString("\n"))
            }
            t == "---" || t == "***" -> { flush(); out += MdBlock.Rule; i++ }
            HEADING.matches(t) -> { flush(); val m = HEADING.find(t)!!; out += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim()); i++ }
            t.startsWith(">") -> {
                flush()
                val q = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) q += lines[i++].trim().removePrefix(">").trim()
                out += MdBlock.Quote(q.joinToString(" "))
            }
            BULLET.matches(line) || NUMBERED.matches(line) -> {
                flush()
                val numbered = NUMBERED.matches(line)
                val re = if (numbered) NUMBERED else BULLET
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val l = lines[i]
                    val m = re.find(l)
                    when {
                        m != null -> { items += m.groupValues[1].trim(); i++ }
                        l.isNotBlank() && l.startsWith(" ") && items.isNotEmpty() -> { items[items.lastIndex] = items.last() + " " + l.trim(); i++ }
                        else -> break
                    }
                }
                out += if (numbered) MdBlock.Numbered(items) else MdBlock.Bullets(items)
            }
            else -> { para += line; i++ }
        }
    }
    flush()
    return out
}

private val INLINE = Regex("\\*\\*(.+?)\\*\\*|\\*(.+?)\\*|_(.+?)_|`(.+?)`|\\[(.+?)]\\((.+?)\\)")

fun parseInline(text: String): List<Inline> {
    val out = mutableListOf<Inline>()
    var last = 0
    for (m in INLINE.findAll(text)) {
        if (m.range.first > last) out += Inline.Text(text.substring(last, m.range.first))
        val g = m.groupValues
        out += when {
            g[1].isNotEmpty() -> Inline.Bold(g[1])
            g[2].isNotEmpty() -> Inline.Italic(g[2])
            g[3].isNotEmpty() -> Inline.Italic(g[3])
            g[4].isNotEmpty() -> Inline.Code(g[4])
            else -> Inline.Link(g[5], g[6])
        }
        last = m.range.last + 1
    }
    if (last < text.length) out += Inline.Text(text.substring(last))
    return out
}

@Composable
private fun inline(text: String): AnnotatedString {
    val c = Omanote.colors
    return buildAnnotatedString {
        for (span in parseInline(text)) when (span) {
            is Inline.Text -> append(span.text)
            is Inline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.ink)) { append(span.text) }
            is Inline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
            is Inline.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = c.surfaceMuted)) { append(span.text) }
            is Inline.Link -> withLink(LinkAnnotation.Url(span.url, TextLinkStyles(SpanStyle(color = c.ink, textDecoration = TextDecoration.Underline)))) { append(span.text) }
        }
    }
}

/** Guide topics and changelog entries, in the web's prose style (14–15sp, relaxed leading). */
@Composable
fun MarkdownView(source: String, modifier: Modifier = Modifier) {
    val c = Omanote.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (b in parseMarkdown(source)) when (b) {
            is MdBlock.Heading -> Text(inline(b.text), Modifier.padding(top = if (b.level <= 2) 8.dp else 4.dp), color = c.ink, fontSize = when (b.level) { 1 -> 24.sp; 2 -> 18.sp; else -> 15.sp }, fontWeight = FontWeight.Bold)
            is MdBlock.Paragraph -> Text(inline(b.text), color = c.inkMuted, fontSize = 15.sp, lineHeight = 24.sp)
            is MdBlock.Bullets -> ListItems(b.items) { "•" }
            is MdBlock.Numbered -> ListItems(b.items) { "${it + 1}." }
            is MdBlock.Quote -> Row {
                Box(Modifier.width(3.dp).height(20.dp).background(c.line))
                Text(inline(b.text), Modifier.padding(start = 12.dp), color = c.inkFaint, fontSize = 15.sp, lineHeight = 24.sp)
            }
            is MdBlock.Code -> Text(b.text, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(c.surfaceMuted).padding(12.dp), color = c.ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            MdBlock.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        }
    }
}

@Composable
private fun ListItems(items: List<String>, marker: (Int) -> String) {
    val c = Omanote.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { index, item ->
            Row {
                Text(marker(index), Modifier.width(20.dp), color = c.inkFaint, fontSize = 15.sp, lineHeight = 24.sp)
                Text(inline(item), color = c.inkMuted, fontSize = 15.sp, lineHeight = 24.sp)
            }
        }
    }
}
