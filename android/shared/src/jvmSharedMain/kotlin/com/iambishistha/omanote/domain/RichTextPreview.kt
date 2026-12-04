package com.iambishistha.omanote.domain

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
}

sealed interface RichLine {
    data object Blank : RichLine
    data class Paragraph(val segments: List<RichSegment>) : RichLine
    /** `number` is the item's position for an ordered list (from its first item's start), null for bullets. */
    data class ListItem(val depth: Int, val number: Int?, val segments: List<RichSegment>) : RichLine
}

private val S = "[$JS_SPACE]"
private val INLINE = Regex(
    "(\\\\[^${JS_SPACE}A-Za-z0-9]|<(?:https?://|mailto:|tel:)[^$JS_SPACE>]+>|\\[[^\\]]+\\]\\([^)]+\\)|(https?://|mailto:|tel:)[^$JS_SPACE<]+|`[^`]+`|\\*\\*[^*]+\\*\\*|\\*[^*$JS_SPACE][^*]*\\*|(?:^|$S)#[a-zA-Z]\\w*|(?:^|$S)@[^$JS_SPACE@]+@[^$JS_SPACE@]+\\.[^$JS_SPACE@]+)",
)
private val MARKDOWN_LINK = Regex("^\\[([^\\]]+)\\]\\(([^)]+)\\)$")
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

/** The whole value as lines (RichTextPreview): blank lines become spacers, list lines nest by indent. */
fun richTextLines(value: String): List<RichLine> {
    data class Level(val ordered: Boolean, val indent: Int, var next: Int)
    val stack = mutableListOf<Level>()
    val out = mutableListOf<RichLine>()
    for (line in value.split(Regex("\r?\n"))) {
        val display = if (line.endsWith("\\")) line.dropLast(1) else line
        if (display.isBlank()) {
            stack.clear()
            out += RichLine.Blank
            continue
        }
        val bullet = BULLET.find(display)
        val ordered = if (bullet == null) ORDERED.find(display) else null
        if (bullet == null && ordered == null) {
            stack.clear()
            out += RichLine.Paragraph(richTextSegments(display))
            continue
        }
        val isOrdered = bullet == null
        val indent = (bullet ?: ordered)!!.groupValues[1].length
        val text = bullet?.groupValues?.get(2) ?: ordered!!.groupValues[3]
        val start = ordered?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it != 0 } ?: 1
        while (stack.isNotEmpty() && (indent < stack.last().indent || (indent == stack.last().indent && stack.last().ordered != isOrdered))) stack.removeAt(stack.lastIndex)
        if (stack.isEmpty() || indent > stack.last().indent) stack += Level(isOrdered, indent, start)
        val level = stack.last()
        val number = if (level.ordered) level.next++ else null
        out += RichLine.ListItem(stack.size - 1, number, richTextSegments(text))
    }
    return out
}
