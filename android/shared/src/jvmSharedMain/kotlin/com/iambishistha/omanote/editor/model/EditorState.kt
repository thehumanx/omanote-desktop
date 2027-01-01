package com.iambishistha.omanote.editor.model

import com.iambishistha.omanote.editor.pm.PmMark
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Which document a state edits. A note holds only paragraphs and lists, as on the web. */
enum class Schema { PAGE, NOTE }

data class Caret(val blockId: String, val offset: Int)

/**
 * An editing session over a flat block list. Every operation is pure and returns a new state.
 * `baseline` is the list the session opened with; [isChanged] compares against it, so a document
 * that's opened and left alone is never written back.
 */
data class EditorState(
    val schema: Schema,
    val blocks: List<Block>,
    val caret: Caret?,
    val baseline: List<Block>,
    /** Marks for the next letters typed at the cursor (the keyboard bar's B with nothing selected); null: those of the text around it. */
    val typing: Set<PmMark>? = null,
) {
    val isChanged: Boolean get() = !blocks.sameContentAs(baseline)

    /** Moving the cursor somewhere else drops any typing marks. */
    fun withCaret(caret: Caret?): EditorState = copy(caret = caret, typing = if (caret == this.caret) typing else null)

    /** The cursor at the very end, on a new line when the document ends in something you can't write after (a picture, a link, code). */
    fun writeAtEnd(): EditorState {
        val last = blocks.lastOrNull()
        val text = last?.richText
        if (last != null && text != null) return withCaret(Caret(last.id, text.text.length))
        val line = Block.Paragraph()
        return copy(blocks = blocks + line, caret = Caret(line.id, 0), typing = null)
    }

    fun editText(blockId: String, newText: String): EditorState {
        val marks = typing?.takeIf { caret?.blockId == blockId }
        val before = blocks.firstOrNull { it.id == blockId }?.richText
        val next = update(blockId) { block ->
            when (block) {
                is Block.CodeBlock -> block.copy(code = newText)
                is Block.Opaque -> block
                else -> block.richText?.let { block.withText(it.applyEdit(newText, marks)) } ?: block
            }
        }
        // Typing marks stay on while typing carries on: the cursor follows the new letters.
        if (marks == null || before == null) return next
        return next.copy(caret = Caret(blockId, before.changedRange(newText).second))
    }

    /** The keyboard bar's mark button with only a cursor: flips [mark] for the letters typed next at [offset]. */
    fun toggleTypingMark(blockId: String, offset: Int, mark: PmMark): EditorState {
        if (schema == Schema.NOTE && mark.type !in NOTE_MARKS) return this
        val text = blocks.firstOrNull { it.id == blockId }?.richText ?: return this
        val here = Caret(blockId, offset)
        val base = (if (caret == here) typing else null) ?: text.marksForTypingAt(offset)
        val next = if (base.any { it.type == mark.type }) base.filterNot { it.type == mark.type }.toSet() else base + mark
        return copy(caret = here, typing = next)
    }

    /** The marks the next typed letters at the cursor will have, for the bar's pressed buttons. */
    fun typingMarksAt(blockId: String, offset: Int): Set<String> {
        if (caret == Caret(blockId, offset)) typing?.let { set -> return set.map { it.type }.toSet() }
        return blocks.firstOrNull { it.id == blockId }?.richText?.marksForTypingAt(offset)?.map { it.type }?.toSet().orEmpty()
    }

    /**
     * The keyboard bar's "Turn into": [blockId] becomes [kind] (a "/" menu id: paragraph,
     * heading1–3, pageTodo, bulletList, orderedList, blockquote, codeBlock), keeping its id and text.
     */
    fun turnInto(blockId: String, kind: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val block = blocks[index]
        if (kindOf(block) == kind) return this
        val text = block.richText ?: (block as? Block.CodeBlock)?.let { RichText(it.code) } ?: return this
        val id = block.id
        val turned: Block = when (kind) {
            "paragraph" -> Block.Paragraph(id = id, text = text)
            "heading1", "heading2", "heading3" -> Block.Heading(id = id, level = kind.last().digitToInt(), text = text)
            "pageTodo" -> Block.TodoBlock(id = id, text = text)
            "bulletList", "orderedList" -> listItem(index, id, ordered = kind == "orderedList", text = text, start = 1)
            "blockquote" -> Block.Quote(id = id, group = newQuoteGroup(), text = text)
            "codeBlock" -> Block.CodeBlock(id = id, code = text.text)
            else -> return this
        }
        val kept = if (block is Block.ListItem && turned !is Block.ListItem) leaveList(index, turned) else replace(index, listOf(turned))
        return kept.copy(blocks = kept.blocks.settled(), typing = null)
    }

    /** The keyboard bar's to-do button: a line becomes a to-do, a to-do becomes text. */
    fun toggleTodo(blockId: String): EditorState =
        turnInto(blockId, if (blocks.firstOrNull { it.id == blockId } is Block.TodoBlock) "paragraph" else "pageTodo")

    /** Enter at [caret]. */
    fun splitAt(caret: Caret): EditorState {
        val index = indexOf(caret.blockId) ?: return this
        val block = blocks[index]
        if (block is Block.CodeBlock) {
            val at = caret.offset.coerceIn(0, block.code.length)
            val code = block.code.substring(0, at) + "\n" + block.code.substring(at)
            return replace(index, listOf(block.copy(code = code))).copy(caret = Caret(block.id, at + 1))
        }
        val text = block.richText ?: return this
        if (text.text.isEmpty()) {
            when (block) {
                is Block.ListItem -> return if (block.depth > 0) {
                    moveItem(index, -1).copy(caret = Caret(block.id, 0))
                } else {
                    leaveList(index, Block.Paragraph(id = block.id)).copy(caret = Caret(block.id, 0))
                }
                is Block.Quote, is Block.TodoBlock ->
                    return replace(index, listOf(Block.Paragraph(id = block.id))).copy(caret = Caret(block.id, 0))
                else -> {}
            }
        }
        // At the start of a heading or a to-do, an empty line goes in above it: the words keep their
        // kind, and a to-do stays the same one.
        if (caret.offset <= 0 && text.text.isNotEmpty() && (block is Block.Heading || block is Block.TodoBlock)) {
            val above = if (block is Block.TodoBlock) Block.TodoBlock() else Block.Paragraph()
            return replace(index, listOf(above, block)).copy(caret = Caret(block.id, 0))
        }
        val (left, right) = text.split(caret.offset.coerceIn(0, text.text.length))
        // The new line keeps this block's id (and so its focused text field); the text before
        // the caret moves to a fresh id. Keys typed before the next frame then land on the right line.
        val id = block.id
        val next: Block = when (block) {
            is Block.Heading -> Block.Paragraph(id = id, text = right)
            is Block.ListItem -> Block.ListItem(id = id, ordered = block.ordered, depth = block.depth, text = right)
            is Block.Quote -> Block.Quote(id = id, group = block.group, text = right, quoteAttrs = block.quoteAttrs)
            is Block.TodoBlock -> Block.TodoBlock(id = id, todoKey = null, text = right)
            else -> Block.Paragraph(id = id, text = right)
        }
        return replace(index, listOf(block.withText(left).withId(newBlockId()), next)).copy(caret = Caret(id, 0))
    }

    /** Backspace at offset 0 of [blockId]. */
    fun mergeBackward(blockId: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val block = blocks[index]
        // An empty code block becomes an ordinary line, as an empty quote does.
        if (block is Block.CodeBlock && block.code.isEmpty()) {
            return replace(index, listOf(Block.Paragraph(id = block.id))).copy(caret = Caret(block.id, 0))
        }
        val text = block.richText ?: return this
        when (block) {
            is Block.ListItem -> return if (block.depth > 0) {
                moveItem(index, -1).copy(caret = Caret(block.id, 0))
            } else {
                leaveList(index, Block.Paragraph(id = block.id, text = text)).copy(caret = Caret(block.id, 0))
            }
            is Block.Heading, is Block.Quote, is Block.TodoBlock ->
                return replace(index, listOf(Block.Paragraph(id = block.id, text = text))).copy(caret = Caret(block.id, 0))
            else -> {}
        }
        if (index == 0) return this
        val prev = blocks[index - 1]
        val prevText = prev.richText
        return when {
            prevText != null -> {
                // The merged line keeps the focused block's id, so focus stays put.
                val merged = prev.withText(prevText + text).withId(block.id)
                copy(blocks = blocks.toMutableList().apply { this[index - 1] = merged; removeAt(index) }, caret = Caret(block.id, prevText.text.length))
            }
            text.text.isEmpty() && blocks.subList(0, index).any { it.selectableText() != null } -> {
                val target = blocks.subList(0, index).last { it.selectableText() != null }
                copy(
                    blocks = blocks.toMutableList().apply { removeAt(index) }.settled(),
                    caret = Caret(target.id, target.selectableText()!!.length),
                )
            }
            // Code is writing, not a picture: the cursor goes to its end and nothing is deleted.
            prev is Block.CodeBlock -> copy(caret = Caret(prev.id, prev.code.length))
            prev is Block.Opaque -> this // Never delete content the editor can't show.
            else -> copy(blocks = blocks.toMutableList().apply { removeAt(index - 1) }, caret = Caret(block.id, 0))
        }
    }

    /**
     * Delete at the end of [blockId]: the next line joins it, as Backspace at that line's start
     * would. An empty paragraph goes instead, so the next line keeps its own kind (a heading stays one).
     */
    fun mergeForward(blockId: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val block = blocks[index]
        val text = block.selectableText() ?: return this
        val next = blocks.getOrNull(index + 1) ?: return this
        if (next is Block.Opaque) return this // Never delete content the editor can't show.
        if (block is Block.Paragraph && text.isEmpty()) {
            // The line the cursor lands on takes this one's id, so the keyboard stays in the same field.
            val target = (index + 1..blocks.lastIndex).firstOrNull { blocks[it].selectableText() != null } ?: return this
            val left = blocks.toMutableList().apply { this[target] = this[target].withId(block.id); removeAt(index) }
            return copy(blocks = left.settled(), caret = Caret(block.id, 0), typing = null)
        }
        val here = Caret(block.id, text.length)
        // A picture, link card or divider goes whole, as Backspace after it does.
        if (next.selectableText() == null) return copy(blocks = blocks.toMutableList().apply { removeAt(index + 1) }, caret = here, typing = null)
        return deleteRange(BlockRange(here, Caret(next.id, 0)), keepId = block.id)
    }

    /** Converts a paragraph that starts with a Markdown trigger into the block it names. */
    fun applyShortcut(blockId: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val block = blocks[index] as? Block.Paragraph ?: return this
        val text = block.text
        val page = schema == Schema.PAGE
        fun rest(prefix: Int) = text.split(prefix).second

        HEADING.find(text.text)?.takeIf { page }?.let { m ->
            return convert(index, Block.Heading(id = block.id, level = m.groupValues[1].length, text = rest(m.value.length)))
        }
        BULLET.find(text.text)?.let { m ->
            return convert(index, listItem(index, block.id, ordered = false, text = rest(m.value.length), start = null))
        }
        ORDERED.find(text.text)?.let { m ->
            return convert(index, listItem(index, block.id, ordered = true, text = rest(m.value.length), start = m.groupValues[1].toInt()))
        }
        if (!page) return this
        if (text.text.startsWith("> ")) {
            val group = (blocks.getOrNull(index - 1) as? Block.Quote)?.group ?: newQuoteGroup()
            return convert(index, Block.Quote(id = block.id, group = group, text = rest(2)))
        }
        for (box in listOf("[] ", "[ ] ")) if (text.text.startsWith(box)) return convert(index, Block.TodoBlock(id = block.id, text = rest(box.length)))
        if (text.text.startsWith("```")) return convert(index, Block.CodeBlock(id = block.id, code = text.text.substring(3)))
        if (text.text == "---") {
            return replace(index, listOf(Block.Divider(), Block.Paragraph(id = block.id))).copy(caret = Caret(block.id, 0))
        }
        return this
    }

    fun indent(blockId: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val item = blocks[index] as? Block.ListItem ?: return this
        val prev = blocks.getOrNull(index - 1) as? Block.ListItem ?: return this
        return if (item.depth > prev.depth) this else moveItem(index, 1)
    }

    fun outdent(blockId: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val item = blocks[index] as? Block.ListItem ?: return this
        return if (item.depth > 0) moveItem(index, -1) else leaveList(index, Block.Paragraph(id = item.id, text = item.text))
    }

    /** Tab (or Shift+Tab) with several lines selected: every list item among them moves one step, and the ones at the edge stay in the list. */
    fun indentRange(range: BlockRange, out: Boolean): EditorState {
        val ids = segments(range).mapTo(HashSet()) { it.blockId }
        var parentMoved = false
        var parentDepth = -1
        val next = blocks.toMutableList()
        for (i in next.indices) {
            val item = next[i] as? Block.ListItem
            if (item == null) { parentMoved = false; parentDepth = -1; continue }
            val inside = parentMoved && item.depth > parentDepth
            if (!inside) { parentMoved = false; parentDepth = item.depth }
            if (item.id !in ids && !inside) continue
            val above = next.getOrNull(i - 1) as? Block.ListItem
            val depth = if (out) (item.depth - 1).coerceAtLeast(0) else (item.depth + 1).coerceAtMost((above?.depth ?: -1) + 1).coerceAtLeast(0)
            if (!inside) parentMoved = depth != item.depth
            if (depth != item.depth) next[i] = item.copy(depth = depth, startsList = item.startsList && out)
        }
        return copy(blocks = next.settled())
    }

    /** Tab in code: four spaces at the cursor, or each selected line moved in. Shift+Tab takes up to four away. */
    fun tabInCode(blockId: String, start: Int, end: Int, out: Boolean): EditorState {
        val block = blocks.firstOrNull { it.id == blockId } as? Block.CodeBlock ?: return this
        val from = minOf(start, end).coerceIn(0, block.code.length)
        val to = maxOf(start, end).coerceIn(0, block.code.length)
        val code = block.code
        if (!out && '\n' !in code.substring(from, to)) {
            return editText(blockId, code.substring(0, from) + CODE_TAB + code.substring(to)).copy(caret = Caret(blockId, from + CODE_TAB.length))
        }
        val first = code.lastIndexOf('\n', from - 1) + 1
        val lines = code.substring(first, to).split('\n')
        val moved = lines.map { if (out) it.drop(it.take(CODE_TAB.length).takeWhile { c -> c == ' ' }.length) else if (it.isEmpty()) it else CODE_TAB + it }
        val text = moved.joinToString("\n")
        val caret = if (from == to) (from - (lines[0].length - moved[0].length)).coerceAtLeast(first) else first + text.length
        return editText(blockId, code.substring(0, first) + text + code.substring(to)).copy(caret = Caret(blockId, caret))
    }

    /** Out of a code block, to the line after it: one is made when the page ends there. Blank lines at the code's end go when [trim]. */
    fun leaveCode(blockId: String, trim: Boolean = false): EditorState {
        val index = indexOf(blockId) ?: return this
        val block = blocks[index] as? Block.CodeBlock ?: return this
        val kept = if (trim) block.copy(code = block.code.trimEnd('\n')) else block
        val after = blocks.getOrNull(index + 1)
        if (after is Block.Paragraph && (!trim || after.text.text.isEmpty())) return replace(index, listOf(kept)).copy(caret = Caret(after.id, 0), typing = null)
        val line = Block.Paragraph()
        return replace(index, listOf(kept, line)).copy(caret = Caret(line.id, 0), typing = null)
    }

    /**
     * [pasted] put in over [start, end) of [blockId]. Words alone join the line. Of several lines, the
     * first joins what's before the cursor and the last takes what's after it; an empty line gives way.
     * The line the cursor ends on keeps [blockId], so the keyboard stays in the same field.
     */
    fun paste(blockId: String, start: Int, end: Int, pasted: List<Block>): EditorState {
        val index = indexOf(blockId) ?: return this
        val block = blocks[index]
        val text = block.richText ?: return this
        val from = minOf(start, end).coerceIn(0, text.text.length)
        val to = maxOf(start, end).coerceIn(0, text.text.length)
        val head = text.split(from).first
        val tail = text.split(to).second
        val here = blocks.mapNotNullTo(HashSet()) { (it as? Block.TodoBlock)?.todoKey } + blocks.mapNotNull { (it as? Block.BookmarkBlock)?.bookmarkKey }
        var items = pasted.map { b ->
            val fresh = b.withId(newBlockId())
            // A copy of a to-do or a link that's still on the page is a new one.
            when {
                fresh is Block.TodoBlock && fresh.todoKey in here -> fresh.copy(todoKey = null, nodeAttrs = null)
                fresh is Block.BookmarkBlock && fresh.bookmarkKey in here -> fresh.copy(bookmarkKey = null, nodeAttrs = null)
                else -> fresh
            }
        }
        if (schema == Schema.NOTE) items = items.mapNotNull(::forNote)
        if (items.isEmpty()) return this
        val first = items.first()
        if (items.size == 1 && first is Block.Paragraph) {
            return replace(index, listOf(block.withText(head + first.text + tail))).copy(caret = Caret(blockId, head.text.length + first.text.text.length), typing = null)
        }
        val out = items.toMutableList()
        val blank = head.text.isEmpty() && block is Block.Paragraph
        if (!blank) {
            if (first.richText != null) out[0] = block.withText(head + first.richText!!) else out.add(0, block.withText(head))
        }
        val last = out.last()
        val lastText = last.richText
        val caretAt: Int
        if (lastText != null) {
            caretAt = lastText.text.length
            out[out.lastIndex] = last.withText(lastText + tail)
        } else {
            caretAt = 0
            out += Block.Paragraph(text = tail)
        }
        out[out.lastIndex] = out.last().withId(blockId)
        if (out.size > 1 && out[0].id == blockId) out[0] = out[0].withId(newBlockId())
        val next = blocks.subList(0, index) + out + blocks.subList(index + 1, blocks.size)
        return copy(blocks = next.settled(), caret = Caret(blockId, caretAt), typing = null)
    }

    /** What a note can hold of a page's block. */
    private fun forNote(block: Block): Block? {
        fun plain(t: RichText) = t.copy(spans = t.spans.filter { it.mark.type in NOTE_MARKS })
        return when (block) {
            is Block.Paragraph -> block.copy(text = plain(block.text))
            is Block.ListItem -> block.copy(text = plain(block.text))
            is Block.BookmarkBlock -> Block.Paragraph(id = block.id, text = RichText(block.url))
            is Block.CodeBlock -> Block.Paragraph(id = block.id, text = RichText(block.code))
            else -> block.richText?.let { Block.Paragraph(id = block.id, text = plain(it)) }
        }
    }

    /** A slash-menu item (ids from the web's `src/lib/tiptap-slash-menu.ts`). */
    fun insertFromSlash(blockId: String, itemId: String): EditorState {
        val index = indexOf(blockId) ?: return this
        if (schema == Schema.NOTE && itemId !in NOTE_SLASH_ITEMS) return this
        val current = blocks[index]
        val text = current.richText ?: RichText.EMPTY
        val empty = text.text.isEmpty()
        fun textBlock(id: String, t: RichText): Block? = when (itemId) {
            "heading1", "heading2", "heading3" -> Block.Heading(id = id, level = itemId.last().digitToInt(), text = t)
            "paragraph" -> Block.Paragraph(id = id, text = t)
            "pageTodo" -> Block.TodoBlock(id = id, text = t)
            "bulletList" -> listItem(index + if (empty) 0 else 1, id, ordered = false, text = t, start = null)
            "orderedList" -> listItem(index + if (empty) 0 else 1, id, ordered = true, text = t, start = 1)
            "blockquote" -> Block.Quote(id = id, group = newQuoteGroup(), text = t)
            "codeBlock" -> Block.CodeBlock(id = id, code = t.text)
            else -> null
        }
        val atomic: Block? = when (itemId) {
            "pageImage" -> Block.ImageBlock()
            "horizontalRule" -> Block.Divider()
            else -> null
        }
        if (atomic != null) {
            val after = Block.Paragraph(id = current.id)
            return if (empty) replace(index, listOf(atomic, after)).copy(caret = Caret(current.id, 0))
            else replace(index, listOf(current.withId(newBlockId()), atomic, after)).copy(caret = Caret(current.id, 0))
        }
        return if (empty) {
            val converted = textBlock(current.id, text) ?: return this
            replace(index, listOf(converted)).copy(caret = Caret(converted.id, 0))
        } else {
            val added = textBlock(current.id, RichText.EMPTY) ?: return this
            replace(index, listOf(current.withId(newBlockId()), added)).copy(caret = Caret(current.id, 0))
        }
    }

    /** An image block after `blockId` (an empty paragraph is replaced), with a fresh paragraph to type into after it. */
    fun insertImageAfter(blockId: String, objectKey: String, bytes: Long): EditorState {
        val index = indexOf(blockId) ?: blocks.lastIndex.coerceAtLeast(0)
        val current = blocks.getOrNull(index)
        val image = Block.ImageBlock(objectKey = objectKey, alt = "", bytes = bytes)
        val next = Block.Paragraph()
        val replaceCurrent = current is Block.Paragraph && current.text.text.isEmpty()
        val head = if (current == null) emptyList() else if (replaceCurrent) blocks.subList(0, index) else blocks.subList(0, index + 1)
        val tail = if (current == null) emptyList() else blocks.subList(index + 1, blocks.size)
        return copy(blocks = head + image + next + tail, caret = Caret(next.id, 0))
    }

    /** An image's width in dp (null: as wide as the page), clamped as the web's resize handle is. */
    fun setImageWidth(blockId: String, width: Int?): EditorState =
        update(blockId) { block -> (block as? Block.ImageBlock)?.copy(width = width?.coerceIn(IMAGE_MIN_WIDTH, IMAGE_MAX_WIDTH)) ?: block }

    /** Removes a block (an image's delete); an emptied document keeps one empty paragraph. */
    fun removeBlock(blockId: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val rest = blocks.subList(0, index) + blocks.subList(index + 1, blocks.size)
        return if (rest.isEmpty()) Block.Paragraph().let { copy(blocks = listOf(it), caret = Caret(it.id, 0)) } else copy(blocks = rest.settled(), caret = null)
    }

    /** A bare URL pasted onto an empty line becomes a link block (PageEditor's handlePaste). */
    fun pasteLink(blockId: String, url: String): EditorState {
        val index = indexOf(blockId) ?: return this
        val next = Block.Paragraph()
        return copy(blocks = blocks.subList(0, index) + Block.BookmarkBlock(url = url) + next + blocks.subList(index + 1, blocks.size), caret = Caret(next.id, 0))
    }

    fun toggleMark(blockId: String, start: Int, end: Int, mark: PmMark): EditorState {
        if (schema == Schema.NOTE && mark.type !in NOTE_MARKS) return this
        return update(blockId) { block -> block.richText?.let { block.withText(it.toggleMark(start, end, mark)) } ?: block }
    }

    // ---------------------------------------------------------------- helpers

    private fun indexOf(blockId: String): Int? = blocks.indexOfFirst { it.id == blockId }.takeIf { it >= 0 }

    private fun update(blockId: String, change: (Block) -> Block): EditorState {
        val index = indexOf(blockId) ?: return this
        return replace(index, listOf(change(blocks[index])))
    }

    private fun replace(index: Int, with: List<Block>): EditorState =
        copy(blocks = blocks.subList(0, index) + with + blocks.subList(index + 1, blocks.size))

    /** The items inside the list item at [index], which move when it does. */
    private fun inside(index: Int): IntRange {
        val depth = (blocks[index] as Block.ListItem).depth
        var end = index
        while ((blocks.getOrNull(end + 1) as? Block.ListItem)?.let { it.depth > depth } == true) end++
        return index + 1..end
    }

    private fun shiftInside(index: Int, by: Int): List<Block> = inside(index).let { kids ->
        blocks.mapIndexed { i, b -> if (i in kids) (b as Block.ListItem).let { it.copy(depth = (it.depth + by).coerceAtLeast(0)) } else b }
    }

    /** The list item at [index] one step in or out, with everything inside it. */
    private fun moveItem(index: Int, by: Int): EditorState {
        val item = blocks[index] as Block.ListItem
        val moved = shiftInside(index, by).toMutableList()
        moved[index] = item.copy(depth = item.depth + by, startsList = item.startsList && by < 0, continuation = false)
        return copy(blocks = moved.settled())
    }

    /** The top-level list item at [index] becomes [line]; what was inside it moves up a step. */
    private fun leaveList(index: Int, line: Block): EditorState =
        copy(blocks = shiftInside(index, -1 - (blocks[index] as Block.ListItem).depth).toMutableList().apply { this[index] = line }.settled())

    private fun convert(index: Int, block: Block): EditorState = replace(index, listOf(block)).copy(caret = Caret(block.id, 0))

    /** A new top-level list item, joining the list just above when it's the same kind. */
    private fun listItem(index: Int, id: String, ordered: Boolean, text: RichText, start: Int?): Block.ListItem {
        val prev = blocks.getOrNull(index - 1) as? Block.ListItem
        val joins = prev != null && prev.depth == 0 && prev.ordered == ordered
        return Block.ListItem(
            id = id,
            ordered = ordered,
            depth = 0,
            text = text,
            startsList = !joins,
            listAttrs = if (!joins && ordered) JsonObject(mapOf("start" to JsonPrimitive(start ?: 1), "type" to kotlinx.serialization.json.JsonNull)) else null,
        )
    }

    private fun newQuoteGroup(): Int = (blocks.filterIsInstance<Block.Quote>().maxOfOrNull { it.group } ?: -1) + 1

    companion object {
        private const val CODE_TAB = "    "
        private val HEADING = Regex("""^(#{1,3}) """)
        private val BULLET = Regex("""^[-*] """)
        private val ORDERED = Regex("""^(\d{1,9})\. """)
        private val NOTE_SLASH_ITEMS = setOf("paragraph", "bulletList", "orderedList")
        private val NOTE_MARKS = setOf("bold", "italic", "strike", "code", "link")

        fun open(schema: Schema, blocks: List<Block>): EditorState {
            val start = blocks.ifEmpty { listOf(Block.Paragraph()) }
            return EditorState(schema, start, caret = null, baseline = start)
        }
    }
}

/** No item deeper than one step inside the item above it, which is all a saved list can say. */
internal fun List<Block>.settled(): List<Block> {
    var above = -1
    return map { b ->
        if (b !is Block.ListItem) { above = -1; return@map b }
        val depth = b.depth.coerceAtMost(above + 1)
        above = depth
        if (depth == b.depth) b else b.copy(depth = depth)
    }
}

/** A block's kind as a "/" menu id ("heading2", "bulletList"…), or null for one that can't be turned into another. */
fun kindOf(block: Block): String? = when (block) {
    is Block.Paragraph -> "paragraph"
    is Block.Heading -> "heading${block.level.coerceIn(1, 3)}"
    is Block.TodoBlock -> "pageTodo"
    is Block.ListItem -> if (block.ordered) "orderedList" else "bulletList"
    is Block.Quote -> "blockquote"
    is Block.CodeBlock -> "codeBlock"
    else -> null
}

/** PageImageNode's MIN_WIDTH / MAX_WIDTH. */
const val IMAGE_MIN_WIDTH = 120
const val IMAGE_MAX_WIDTH = 720
