package com.iambishistha.omanote.editor.model

/**
 * Undo and redo for one open page (the keyboard bar). Each step is the page as it was before an
 * edit; a run of typing in one line counts as one step until a pause of [groupMs]. Kept in memory
 * only, at most [cap] steps.
 */
class EditHistory(private val cap: Int = 100, private val groupMs: Long = 1_000) {
    private data class Step(val blocks: List<Block>, val caret: Caret?)

    private val undos = ArrayDeque<Step>()
    private val redos = ArrayDeque<Step>()
    private var lastAt = Long.MIN_VALUE
    private var lastTyping: String? = null

    val canUndo: Boolean get() = undos.isNotEmpty()
    val canRedo: Boolean get() = redos.isNotEmpty()

    /** [before] became [after] at [at] (ms). A cursor move alone isn't a step. */
    fun record(before: EditorState, after: EditorState, at: Long) {
        if (before.blocks == after.blocks) return
        val typing = typingBlock(before.blocks, after.blocks)
        val joins = typing != null && typing == lastTyping && at - lastAt < groupMs
        if (!joins) {
            undos.addLast(Step(before.blocks, before.caret))
            while (undos.size > cap) undos.removeFirst()
        }
        redos.clear()
        lastAt = at
        lastTyping = typing
    }

    /** Forgets every step: another document is open. */
    fun clear() { undos.clear(); redos.clear(); lastTyping = null }

    /** The page one step back, or null with nothing to undo. */
    fun undo(current: EditorState): EditorState? {
        val step = undos.removeLastOrNull() ?: return null
        redos.addLast(Step(current.blocks, current.caret))
        lastTyping = null
        return current.copy(blocks = step.blocks, caret = step.caret, typing = null)
    }

    /** The page one step forward again, or null with nothing to redo. */
    fun redo(current: EditorState): EditorState? {
        val step = redos.removeLastOrNull() ?: return null
        undos.addLast(Step(current.blocks, current.caret))
        lastTyping = null
        return current.copy(blocks = step.blocks, caret = step.caret, typing = null)
    }

    /** The one line whose text alone changed (typing), or null for any other kind of edit. */
    private fun typingBlock(before: List<Block>, after: List<Block>): String? {
        if (before.size != after.size) return null
        var changed: String? = null
        for (i in before.indices) {
            val b = before[i]
            val a = after[i]
            if (b == a) continue
            if (changed != null || b.id != a.id || b::class != a::class) return null
            if (b is Block.CodeBlock && a is Block.CodeBlock) { if (b.copy(code = a.code) != a) return null }
            else if (b.richText == null || b.withText(a.richText!!) != a) return null
            changed = b.id
        }
        return changed
    }
}
