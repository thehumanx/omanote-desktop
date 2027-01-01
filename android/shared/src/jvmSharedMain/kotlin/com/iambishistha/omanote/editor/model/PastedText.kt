package com.iambishistha.omanote.editor.model

import com.iambishistha.omanote.editor.markdown.NoteMarkdown
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Several pasted lines as blocks: list items, headings, quotes, to-dos, code and dividers by the
 * marks people and other apps write them with; lines that touch stay one paragraph, and a blank line
 * starts another. Only bold, code and links are read inside a line, so a path or a sum comes in as it was.
 * A note holds paragraphs and lists: there the other marks stay as typed.
 */
fun pastedBlocks(text: String, schema: Schema): List<Block> {
    val page = schema == Schema.PAGE
    val out = mutableListOf<Block>()
    val levels = mutableListOf<Int>()
    var paragraph: StringBuilder? = null
    var code: StringBuilder? = null
    var blanks = 0
    val quotes = 1_000_000 // Its own group; only blocks side by side share one.

    fun flush() { paragraph?.let { out += Block.Paragraph(text = inline(it.toString())) }; paragraph = null }
    for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
        code?.let { c ->
            if (raw.trim() == "```") { out += Block.CodeBlock(code = c.toString().removeSuffix("\n")); code = null } else c.append(raw).append('\n')
            return@let
        } ?: run {
            if (raw.isBlank()) { flush(); blanks++; return@run }
            val item = ITEM.matchEntire(raw)
            val line = raw.trim()
            if (item == null) levels.clear()
            when {
                item != null -> {
                    flush()
                    val indent = item.groupValues[1].sumOf { if (it == '\t') 4L else 1L }.toInt()
                    val number = item.groupValues[3].toIntOrNull()
                    val body = item.groupValues[4]
                    val box = BOX.find(body)
                    if (page && box != null && number == null) {
                        levels.clear()
                        out += Block.TodoBlock(text = inline(body.substring(box.value.length)))
                    } else {
                        while (levels.isNotEmpty() && indent < levels.last()) levels.removeAt(levels.lastIndex)
                        if (levels.isEmpty() || indent > levels.last() + 1) levels += indent
                        val depth = levels.size - 1
                        val before = out.lastOrNull() as? Block.ListItem
                        val starts = before == null || blanks > 1 || (before.depth == depth && before.ordered != (number != null)) || before.depth < depth
                        out += Block.ListItem(
                            ordered = number != null, depth = depth, text = inline(body), startsList = starts,
                            listAttrs = if (starts && number != null) JsonObject(mapOf("start" to JsonPrimitive(number), "type" to JsonNull)) else null,
                        )
                    }
                }
                page && line.startsWith("```") -> { flush(); code = StringBuilder() }
                page && HEADING_LINE.containsMatchIn(line) -> {
                    flush()
                    val mark = line.takeWhile { it == '#' }.length
                    out += Block.Heading(level = mark.coerceAtMost(3), text = inline(line.substring(mark).trim()))
                }
                page && line.startsWith("> ") -> { flush(); out += Block.Quote(group = quotes, text = inline(line.substring(2))) }
                page && RULE_LINE.matches(line) -> { flush(); out += Block.Divider() }
                else -> paragraph?.append('\n')?.append(raw) ?: run { paragraph = StringBuilder(raw) }
            }
            blanks = 0
        }
    }
    flush()
    code?.let { out += Block.CodeBlock(code = it.toString().removeSuffix("\n")) }
    return out
}

private val ITEM = Regex("""^([ \t]*)([-*+•]|(\d{1,9})[.)])[ \t]+(.+)$""")
private val BOX = Regex("""^\[[ xX]?] """)
private val HEADING_LINE = Regex("""^#{1,6} """)
private val RULE_LINE = Regex("""^(-{3,}|\*{3,}|_{3,})$""")
private val FORMATTED = Regex("""\*\*[^*\s][^*]*\*\*|`[^`]+`|\[[^\]]+]\(https?://[^)\s]+\)""")

private fun inline(line: String): RichText {
    var out = RichText()
    var from = 0
    for (m in FORMATTED.findAll(line)) {
        out = out + RichText(line.substring(from, m.range.first)) + NoteMarkdown.parseInline(m.value)
        from = m.range.last + 1
    }
    return out + RichText(line.substring(from))
}

/**
 * What was last copied inside omanote, with its formatting. The clipboard itself holds the plain
 * words; a paste of those same words brings the formatting back. Kept in memory only.
 */
object CopiedText {
    private var copied: Pair<String, List<Block>>? = null

    fun set(text: String, blocks: List<Block>) { copied = text to blocks }

    /** The blocks [text] was copied as, or null when it came from somewhere else. */
    fun of(text: String): List<Block>? = copied?.takeIf { it.first.isNotEmpty() && it.first == text.replace("\r\n", "\n") }?.second
}
