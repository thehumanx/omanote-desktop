package com.iambishistha.omanote.editor.model

import com.iambishistha.omanote.editor.pm.PmMark
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A selection that crosses blocks: from [anchor] (where the drag or select-all began) to [focus].
 * Each block is its own text field, so a field can only select inside itself; the editor holds
 * this instead when the selection reaches past one block (a mouse drag across lines, Ctrl+A).
 */
data class BlockRange(val anchor: Caret, val focus: Caret)

/** One block's part of a [BlockRange], as offsets into its text. */
data class RangeSegment(val blockId: String, val start: Int, val end: Int)

/** The text a block holds for selecting: its rich text, a code block's code, or null (images, dividers…). */
fun Block.selectableText(): String? = richText?.text ?: (this as? Block.CodeBlock)?.code

/** The whole document, from the first line's start to the last line's end; null when there's no text to select. */
fun EditorState.selectAllRange(): BlockRange? {
    val first = blocks.firstOrNull { it.selectableText() != null } ?: return null
    val last = blocks.last { it.selectableText() != null }
    return BlockRange(Caret(first.id, 0), Caret(last.id, last.selectableText()!!.length))
}

/** [range]'s ends in document order, clamped to their blocks' text; null when either block is gone. */
fun EditorState.ordered(range: BlockRange): Pair<Caret, Caret>? {
    fun clamp(c: Caret): Pair<Int, Caret>? {
        val i = blocks.indexOfFirst { it.id == c.blockId }.takeIf { it >= 0 } ?: return null
        val len = blocks[i].selectableText()?.length ?: return null
        return i to c.copy(offset = c.offset.coerceIn(0, len))
    }
    val (ai, a) = clamp(range.anchor) ?: return null
    val (fi, f) = clamp(range.focus) ?: return null
    return if (ai < fi || (ai == fi && a.offset <= f.offset)) a to f else f to a
}

/** Each text block's part of [range], in document order (an empty line in the middle has an empty part). */
fun EditorState.segments(range: BlockRange): List<RangeSegment> {
    val (start, end) = ordered(range) ?: return emptyList()
    val from = blocks.indexOfFirst { it.id == start.blockId }
    val to = blocks.indexOfFirst { it.id == end.blockId }
    return (from..to).mapNotNull { i ->
        val block = blocks[i]
        val len = block.selectableText()?.length ?: return@mapNotNull null
        RangeSegment(block.id, if (i == from) start.offset else 0, if (i == to) end.offset else len)
    }
}

/** True when [range] selects nothing (both ends at the same place). */
fun EditorState.isEmpty(range: BlockRange): Boolean = ordered(range)?.let { (a, b) -> a == b } ?: true

/** The selected text as plain lines, for the clipboard. */
fun EditorState.rangeText(range: BlockRange): String = segments(range).joinToString("\n") { seg ->
    blocks.first { it.id == seg.blockId }.selectableText()!!.substring(seg.start, seg.end)
}

/** Mark types every selected letter has (empty parts, the blank lines, don't count). */
fun EditorState.marksAcross(range: BlockRange): Set<String> {
    val parts = segments(range).filter { it.end > it.start }
    if (parts.isEmpty()) return emptySet()
    return parts.map { seg -> blocks.first { it.id == seg.blockId }.richText?.marksAt(seg.start, seg.end).orEmpty() }
        .reduce { acc, set -> acc intersect set }
}

/**
 * Bold (or another mark) over everything in [range]: removed everywhere when every selected
 * letter already has it, otherwise added where it's missing, as one mark button does in one block.
 */
fun EditorState.toggleMarkAcross(range: BlockRange, mark: PmMark): EditorState {
    val parts = segments(range).filter { it.end > it.start && blocks.first { b -> b.id == it.blockId }.richText != null }
    val allHave = mark.type in marksAcross(range)
    return parts.fold(this) { state, seg ->
        val has = mark.type in state.blocks.first { it.id == seg.blockId }.richText!!.marksAt(seg.start, seg.end)
        if (allHave || !has) state.toggleMark(seg.blockId, seg.start, seg.end, mark) else state
    }
}

/** Every selected letter links to [url], replacing any link it had. */
fun EditorState.linkAcross(range: BlockRange, url: String): EditorState {
    val link = PmMark("link", JsonObject(mapOf("href" to JsonPrimitive(url))))
    val linked = if ("link" in marksAcross(range)) toggleMarkAcross(range, link) else this
    return linked.segments(range).filter { it.end > it.start }.fold(linked) { state, seg ->
        val has = state.blocks.first { it.id == seg.blockId }.richText?.marksAt(seg.start, seg.end) ?: return@fold state
        val bare = if ("link" in has) state.toggleMark(seg.blockId, seg.start, seg.end, link) else state
        bare.toggleMark(seg.blockId, seg.start, seg.end, link)
    }
}

/**
 * Deletes [range]. Across blocks, the first block keeps its kind and takes the text after the
 * range from the last one; the blocks between go, except content the editor can't show
 * ([Block.Opaque]), which is never deleted. The joined block takes [keepId] when that's one of
 * its two ends, so the text field with the keyboard stays the same field.
 */
fun EditorState.deleteRange(range: BlockRange, keepId: String? = null): EditorState {
    val (start, end) = ordered(range) ?: return this
    val from = blocks.indexOfFirst { it.id == start.blockId }
    val to = blocks.indexOfFirst { it.id == end.blockId }
    val first = blocks[from]
    val last = blocks[to]
    val id = keepId?.takeIf { it == first.id || it == last.id } ?: first.id
    val joined: Block = when {
        first is Block.CodeBlock -> first.copy(code = first.code.substring(0, start.offset) + last.selectableText()!!.substring(end.offset))
        else -> {
            val head = first.richText!!.split(start.offset).first
            val tail = last.richText?.split(end.offset)?.second ?: RichText(last.selectableText()!!.substring(end.offset))
            first.withText(head + tail)
        }
    }.withId(id)
    val kept = if (to > from) blocks.subList(from + 1, to).filterIsInstance<Block.Opaque>() else emptyList()
    val next = blocks.subList(0, from) + joined + kept + blocks.subList(to + 1, blocks.size)
    return copy(blocks = next.settled(), caret = Caret(id, start.offset), typing = null)
}

/** Typing or pasting [text] over [range]: the range goes and the text lands where it began. */
fun EditorState.replaceRange(range: BlockRange, text: String, keepId: String? = null): EditorState {
    val cut = deleteRange(range, keepId)
    if (text.isEmpty()) return cut
    val caret = cut.caret ?: return cut
    val block = cut.blocks.first { it.id == caret.blockId }
    val raw = block.selectableText()!!
    val edited = cut.editText(block.id, raw.substring(0, caret.offset) + text + raw.substring(caret.offset))
    return edited.copy(caret = Caret(block.id, caret.offset + text.length))
}

/** [range]'s blocks, with their kinds and formatting: what a copy inside omanote keeps. */
fun EditorState.slice(range: BlockRange): List<Block> {
    val (start, end) = ordered(range) ?: return emptyList()
    val from = blocks.indexOfFirst { it.id == start.blockId }
    val to = blocks.indexOfFirst { it.id == end.blockId }
    return blocks.subList(from, to + 1).mapIndexedNotNull { i, block ->
        val a = if (i == 0) start.offset else 0
        val text = block.richText
        when {
            block is Block.Opaque -> null
            block is Block.CodeBlock -> {
                val part = block.code.substring(a, if (from + i == to) end.offset else block.code.length)
                // Words from a line of code are words; whole lines, or all of it, stay code.
                if (from == to && part != block.code && '\n' !in part) Block.Paragraph(text = RichText(part)) else block.copy(code = part)
            }
            text == null -> block
            else -> {
                val b = if (from + i == to) end.offset else text.text.length
                val part = block.withText(text.split(b).first.split(a).second)
                // Words from inside one line are only words.
                if (from == to) Block.Paragraph(text = part.richText!!) else part
            }
        }
    }
}
