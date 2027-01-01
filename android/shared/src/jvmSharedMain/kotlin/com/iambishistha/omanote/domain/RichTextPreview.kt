package com.iambishistha.omanote.domain

import com.iambishistha.omanote.editor.markdown.NoteMarkdown
import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.RichText
import com.iambishistha.omanote.editor.model.listNumbers
import com.iambishistha.omanote.editor.model.richText

/**
 * Port of src/components/rich-text.tsx's parsing: a note body or title as lines (paragraphs,
 * blank spacers, list items) of inline segments (text, links, hashtags, code, bold, italic).
 */
sealed interface RichSegment {
    data class Text(val text: String) : RichSegment
    data class Link(val label: String, val href: String) : RichSegment
    data class Hashtag(val name: String) : RichSegment
    data class Mention(val email: String) : RichSegment
    data class Code(val text: String) : RichSegment
    data class Bold(val text: String) : RichSegment
    data class Italic(val text: String) : RichSegment
    /** Words of a note with any mix of formatting, and the [href] they open. */
    data class Styled(val text: String, val marks: Set<String>, val href: String? = null) : RichSegment
}

sealed interface RichLine {
    data object Blank : RichLine
    data class Paragraph(val segments: List<RichSegment>) : RichLine
    /** `number` is the item's position for an ordered list (from its first item's start), null for bullets. */
    data class ListItem(
        val depth: Int,
        val number: Int?,
        val segments: List<RichSegment>,
        /** A further line of the item above: it sits under that one's words, with no marker of its own. */
        val goesOn: Boolean = false,
    ) : RichLine
}

private val S = "[$JS_SPACE]"
private val INLINE = Regex(
    "(\\\\[^${JS_SPACE}A-Za-z0-9]|<(?:https?://|mailto:|tel:)[^$JS_SPACE>]+>|\\[[^\\]]+\\]\\([^)]+\\)|(https?://|mailto:|tel:)[^$JS_SPACE<]+|`[^`]+`|\\*\\*[^*]+\\*\\*|\\*[^*$JS_SPACE][^*]*\\*|(?:^|$S)#[a-zA-Z]\\w*|(?:^|$S)@[^$JS_SPACE@]+@[^$JS_SPACE@]+\\.[^$JS_SPACE@]+)",
)
private val MARKDOWN_LINK = Regex("^\\[([^\\]]+)\\]\\(([^)]+)\\)$")

/** What a tab at a list line's start counts for, in spaces. */
private const val TAB_WIDTH = 4

private val BULLET = Regex("^($S*)[-*+]$S+(.+)$")
private val ORDERED = Regex("^($S*)(\\d+)\\.$S+(.+)$")
private fun isSpace(c: Char) = Regex(S).matches(c.toString())

private fun parseLinkToken(token: String): RichSegment.Link? {
    if (token.startsWith("[")) {
        val m = MARKDOWN_LINK.find(token) ?: return null
        return normalizeLinkUrl(m.groupValues[2])?.let { RichSegment.Link(m.groupValues[1], it) }
    }
    if (token.startsWith("<") && token.endsWith(">")) {
        val inner = token.substring(1, token.length - 1)
        return normalizeLinkUrl(inner)?.let { RichSegment.Link(inner, it) }
    }
    if (token.startsWith("http") || token.startsWith("mailto:") || token.startsWith("tel:")) {
        return normalizeLinkUrl(token)?.let { RichSegment.Link(token, it) }
    }
    return null
}

/** One line's inline segments (inlineNodes). Adjacent text is merged. */
fun richTextSegments(text: String): List<RichSegment> {
    val out = mutableListOf<RichSegment>()
    fun addText(t: String) {
        if (t.isEmpty()) return
        val last = out.lastOrNull()
        if (last is RichSegment.Text) out[out.lastIndex] = RichSegment.Text(last.text + t) else out += RichSegment.Text(t)
    }
    var lastIndex = 0
    for (m in INLINE.findAll(text)) {
        val token = m.value
        val index = m.range.first
        addText(text.substring(lastIndex, index))
        val hash = token.indexOf('#')
        val at = token.indexOf('@')
        when {
            token.length == 2 && token.startsWith("\\") -> addText(token.substring(1))
            hash != -1 && (hash == 0 || isSpace(token[hash - 1])) -> {
                addText(token.substring(0, hash))
                out += RichSegment.Hashtag(token.substring(hash + 1))
            }
            at != -1 && (at == 0 || isSpace(token[at - 1])) -> {
                addText(token.substring(0, at))
                out += RichSegment.Mention(token.substring(at + 1).lowercase())
            }
            token.startsWith("[") || token.startsWith("<") || token.startsWith("http") || token.startsWith("mailto:") || token.startsWith("tel:") ->
                parseLinkToken(token)?.let { out += it } ?: addText(token)
            token.startsWith("`") -> out += RichSegment.Code(token.substring(1, token.length - 1))
            token.startsWith("**") -> out += RichSegment.Bold(token.substring(2, token.length - 2))
            token.startsWith("*") -> out += RichSegment.Italic(token.substring(1, token.length - 1))
            else -> addText(token)
        }
        lastIndex = m.range.last + 1
    }
    addText(text.substring(lastIndex))
    return out
}

/**
 * The whole value as lines (RichTextPreview): blank lines become spacers. Lists nest and number as
 * they do while editing ([com.iambishistha.omanote.editor.markdown.NoteMarkdown]): an item is inside
 * the one above only when it's indented to that one's text, so a stray space or two nests nothing.
 */
fun richTextLines(value: String): List<RichLine> {
    data class Level(val ordered: Boolean, val indent: Int, val textAt: Int, var next: Int)
    var blanks = 0
    val stack = mutableListOf<Level>()
    val out = mutableListOf<RichLine>()
    for (line in value.split(Regex("\r?\n"))) {
        val display = if (line.endsWith("\\")) line.dropLast(1) else line
        if (display.isBlank()) {
            blanks++
            out += RichLine.Blank
            continue
        }
        val bullet = BULLET.find(display)
        val ordered = if (bullet == null) ORDERED.find(display) else null
        if (bullet == null && ordered == null) {
            stack.clear()
            blanks = 0
            out += RichLine.Paragraph(richTextSegments(display))
            continue
        }
        val isOrdered = bullet == null
        val indent = (bullet ?: ordered)!!.groupValues[1].sumOf { if (it == '\t') TAB_WIDTH else 1 }
        val textAt = indent + (ordered?.groupValues?.get(2)?.length ?: 0) + 2
        val text = bullet?.groupValues?.get(2) ?: ordered!!.groupValues[3]
        val start = ordered?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it != 0 } ?: 1
        while (stack.isNotEmpty() && indent < stack.last().indent) stack.removeAt(stack.lastIndex)
        val above = stack.lastOrNull()
        if (above == null || indent >= above.textAt) {
            stack += Level(isOrdered, indent, textAt, start)
        } else {
            // The same list goes on over one blank line; two, or another kind of marker, start a new one.
            val goesOn = above.ordered == isOrdered && blanks < 2
            stack[stack.lastIndex] = Level(isOrdered, indent, textAt, if (goesOn) above.next else start)
        }
        blanks = 0
        val level = stack.last()
        val number = if (level.ordered) level.next++ else null
        out += RichLine.ListItem(stack.size - 1, number, richTextSegments(text))
    }
    return out
}

/**
 * A note as it's read: from the same blocks the editor shows ([NoteMarkdown]), so that nothing looks
 * one way while typing and another once saved. Blocks are a [RichLine.Blank] apart, a list's items aren't.
 */
fun noteLines(body: String): List<RichLine> {
    val blocks = NoteMarkdown.toBlocks(body)
    val numbers = listNumbers(blocks)
    val out = mutableListOf<RichLine>()
    var above: Block? = null
    var number: Int? = null
    for (block in blocks) {
        val text = block.richText ?: continue
        if (above != null && !(above is Block.ListItem && block is Block.ListItem)) out += RichLine.Blank
        above = block
        if (block is Block.ListItem && !block.continuation) number = numbers[block.id]
        var from = 0
        text.text.split('\n').forEachIndexed { i, line ->
            val segments = noteSegments(text.split(from + line.length).first.split(from).second)
            from += line.length + 1
            out += if (block is Block.ListItem) RichLine.ListItem(block.depth, number, segments, goesOn = i > 0 || block.continuation) else RichLine.Paragraph(segments)
        }
    }
    return out
}

/** Addresses, hashtags and people in words with no link or code on them. */
private val FOUND = Regex("(?:https?://|mailto:|tel:)[^$JS_SPACE<]+|(?<![^$JS_SPACE])#[a-zA-Z]\\w*|(?<![^$JS_SPACE])@[^$JS_SPACE@]+@[^$JS_SPACE@]+\\.[^$JS_SPACE@]+")

private fun noteSegments(rich: RichText): List<RichSegment> {
    data class Found(val start: Int, val end: Int, val segment: RichSegment)
    val found = FOUND.findAll(rich.text).mapNotNull { m ->
        if (rich.spans.any { (it.mark.type == "link" || it.mark.type == "code") && it.start <= m.range.last && it.end > m.range.first }) return@mapNotNull null
        val token = m.value
        val segment = when (token[0]) {
            '#' -> RichSegment.Hashtag(token.substring(1))
            '@' -> RichSegment.Mention(token.substring(1).lowercase())
            else -> normalizeLinkUrl(token)?.let { RichSegment.Link(token, it) } ?: return@mapNotNull null
        }
        Found(m.range.first, m.range.last + 1, segment)
    }.toList()
    val cuts = (rich.spans.flatMap { listOf(it.start, it.end) } + 0 + rich.text.length).toSortedSet()
    val out = mutableListOf<RichSegment>()
    fun words(from: Int, to: Int) {
        for ((a, b) in cuts.filter { it > from && it < to }.let { listOf(from) + it + to }.zipWithNext()) {
            if (a >= b) continue
            val here = rich.spans.filter { it.start <= a && it.end >= b }
            val marks = here.mapTo(HashSet()) { it.mark.type }
            val href = rich.linkAt(a)
            out += if (marks.isEmpty()) RichSegment.Text(rich.text.substring(a, b)) else RichSegment.Styled(rich.text.substring(a, b), marks - "link", href?.let { normalizeLinkUrl(it) })
        }
    }
    var at = 0
    for (f in found) { words(at, f.start); out += f.segment; at = f.end }
    words(at, rich.text.length)
    return out
}
