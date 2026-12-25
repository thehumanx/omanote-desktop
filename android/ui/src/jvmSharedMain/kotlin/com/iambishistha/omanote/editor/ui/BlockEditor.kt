package com.iambishistha.omanote.editor.ui

import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import com.iambishistha.omanote.ui.theme.placeholder
import androidx.compose.ui.layout.boundsInWindow
import com.iambishistha.omanote.editor.model.IMAGE_MIN_WIDTH
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.iambishistha.omanote.ui.bookmarks.BookmarkCard
import androidx.compose.ui.Alignment
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.domain.normalizeLinkUrl
import com.iambishistha.omanote.platform.RemoteImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.Icon
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.BlockRange
import com.iambishistha.omanote.editor.model.deleteRange
import com.iambishistha.omanote.editor.model.isEmpty
import com.iambishistha.omanote.editor.model.marksAcross
import com.iambishistha.omanote.editor.model.ordered
import com.iambishistha.omanote.editor.model.rangeText
import com.iambishistha.omanote.editor.model.replaceRange
import com.iambishistha.omanote.editor.model.segments
import com.iambishistha.omanote.editor.model.selectAllRange
import com.iambishistha.omanote.editor.model.toggleMarkAcross
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.pointer.isShiftPressed as pointerShift
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import com.iambishistha.omanote.editor.model.Caret
import com.iambishistha.omanote.editor.model.EditorState
import com.iambishistha.omanote.editor.model.RichText
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.editor.model.richText
import com.iambishistha.omanote.editor.pm.PmMark
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private val SHORTCUTS = listOf("# ", "## ", "### ", "- ", "* ", "> ", "[] ", "```")
private val ORDERED_SHORTCUT = Regex("""^\d{1,9}\. """)

/** True when the caret sits right after a Markdown trigger the user just typed. */
internal fun isShortcutTrigger(raw: String, caret: Int): Boolean =
    SHORTCUTS.any { raw.startsWith(it) && caret == it.length } ||
        ORDERED_SHORTCUT.find(raw)?.let { caret == it.value.length } == true ||
        (raw == "---" && caret == 3)

/** The number shown before each ordered list item. */
internal fun listNumbers(blocks: List<Block>): Map<String, Int> {
    val out = mutableMapOf<String, Int>()
    val counters = mutableMapOf<Int, Int>()
    val kinds = mutableMapOf<Int, Boolean>()
    for (block in blocks) {
        if (block !is Block.ListItem) {
            counters.clear(); kinds.clear(); continue
        }
        if (block.continuation) continue
        counters.keys.removeAll { it > block.depth }
        kinds.keys.removeAll { it > block.depth }
        if (block.startsList || kinds[block.depth] != block.ordered || block.depth !in counters) {
            val start = (block.listAttrs?.get("start") as? JsonPrimitive)?.intOrNull ?: 1
            counters[block.depth] = start - 1
            kinds[block.depth] = block.ordered
        }
        counters[block.depth] = counters.getValue(block.depth) + 1
        if (block.ordered) out[block.id] = counters.getValue(block.depth)
    }
    return out
}

/**
 * The native block editor. Owns no document state: every change goes out through [onStateChange]
 * as a new [EditorState].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BlockEditor(
    state: EditorState,
    onStateChange: (EditorState) -> Unit,
    modifier: Modifier = Modifier,
    /** False inside a list (a note edited in place): the editor grows with its text instead of scrolling. */
    scrollable: Boolean = true,
    contentPadding: Dp = 16.dp,
    /** Shown in an empty document ("Write a note"). */
    placeholder: String? = null,
    /** A page's checklist, link and image blocks reach their rows and files through this. */
    host: PageBlockHost? = null,
    /** Hands out a "focus the last block" call (true when it took), for a host that must focus the editor itself. */
    focusHandle: ((() -> Boolean) -> Unit)? = null,
    /** Which block has the cursor and what's selected (null: none), for a page's keyboard bar. */
    onFocus: ((EditorFocus?) -> Unit)? = null,
    /** A link pasted into the empty document (the composer: it becomes a bookmark). Null: pasted as text. */
    onLinkIntoEmpty: ((String) -> Unit)? = null,
) {
    val current by rememberUpdatedState(state)
    // The image tapped to edit (its size handle and delete); typing anywhere puts it down.
    var selectedImage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.caret?.blockId) { if (state.caret != null) selectedImage = null }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    focusHandle?.let { give -> androidx.compose.runtime.SideEffect { give { runCatching { requesters[current.blocks.last().id]!!.requestFocus() }.isSuccess } } }
    val bringers = remember { mutableMapOf<String, BringIntoViewRequester>() }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var focusedId by remember { mutableStateOf<String?>(null) }
    var selections by remember { mutableStateOf(mapOf<String, TextRange>()) }
    var slash by remember { mutableStateOf<Pair<String, String>?>(null) }
    // A selection across blocks (Ctrl+A, a mouse drag over several lines); null while the
    // selection, if any, is inside one field. Dropped once it no longer fits the document.
    var range by remember { mutableStateOf<BlockRange?>(null) }
    val liveRange = range?.takeIf { !state.isEmpty(it) }
    val rangeParts = liveRange?.let { r -> state.segments(r).associate { it.blockId to TextRange(it.start, it.end) } }.orEmpty()
    // Where each field's text is, to find the block and letter under the mouse during a drag.
    val geometry = remember { mutableMapOf<String, FieldGeometry>() }
    val area = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val outer = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    // A mouse button held in the text: the floating toolbar waits for the drag to end.
    var mouseDown by remember { mutableStateOf(false) }
    // A drag's start (in the blocks column, so it stays on its letter as the list scrolls) and
    // where the mouse is now (in the window, where it stays put while the list moves under it).
    val drag = remember { arrayOfNulls<Offset>(2) }
    // The text a link is being asked for (its dialog takes the keyboard, which puts the toolbar away).
    var linkFor by remember { mutableStateOf<BlockRange?>(null) }
    androidx.compose.runtime.SideEffect { geometry.keys.retainAll(state.blocks.mapTo(HashSet()) { it.id }) }

    /** The block and offset under [pos] (in the blocks column): the nearest line when it's between or past them. */
    fun hit(pos: Offset): Caret? {
        val column = area[0]?.takeIf { it.isAttached } ?: return null
        var best: Pair<Float, Caret>? = null
        for (block in current.blocks) {
            val g = geometry[block.id] ?: continue
            val coords = g.coords?.takeIf { it.isAttached } ?: continue
            val layout = g.layout ?: continue
            val text = block.richText?.text ?: (block as? Block.CodeBlock)?.code ?: continue
            val local = coords.localPositionOf(column, pos)
            val height = coords.size.height.toFloat()
            val distance = when {
                local.y < 0f -> -local.y
                local.y > height -> local.y - height
                else -> 0f
            }
            if (best != null && distance >= best.first) continue
            // Above a line: its start; below it: its end; on it: the letter under the mouse.
            val offset = when {
                local.y < 0f -> 0
                local.y > height -> text.length
                else -> layout.getOffsetForPosition(local) - 1
            }
            best = distance to Caret(block.id, offset.coerceIn(0, text.length))
            if (distance == 0f) break
        }
        return best?.second
    }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val numbers = listNumbers(state.blocks)
    val ink = MaterialTheme.colorScheme.onSurface
    // The app's font and the same size and lines as a note being read (NoteText).
    val body = noteBodyStyle().copy(color = ink)

    fun eventsFor(block: Block, raw: () -> String) = FieldEvents(
        onEdit = { newRaw, sel ->
            val across = range?.takeIf { !current.isEmpty(it) }
            if (across != null) {
                // Typed or pasted over a selection that crosses blocks: only what came in counts,
                // whatever the field itself had selected.
                val (from, to) = RichText(raw()).changedRange(newRaw)
                range = null
                slash = null
                onStateChange(current.replaceRange(across, newRaw.substring(from, to), keepId = block.id))
                return@FieldEvents
            }
            val intoEmpty = onLinkIntoEmpty?.takeIf { current.blocks.size == 1 && block is Block.Paragraph && block.text.text.isEmpty() && sel.collapsed }
            val emptyLink = intoEmpty?.let { pastedLink(newRaw) }
            if (intoEmpty != null && emptyLink != null) {
                slash = null
                intoEmpty(emptyLink)
                return@FieldEvents
            }
            val pastedUrl = if (current.schema == Schema.PAGE && block is Block.Paragraph && block.text.text.isEmpty() && sel.collapsed) pastedLink(newRaw) else null
            if (pastedUrl != null) {
                slash = null
                onStateChange(current.pasteLink(block.id, pastedUrl))
                return@FieldEvents
            }
            var next = current.editText(block.id, newRaw).withCaret(Caret(block.id, sel.start))
            if (block is Block.Paragraph && sel.collapsed && isShortcutTrigger(newRaw, sel.start)) next = next.applyShortcut(block.id)
            slash = if (current.schema == Schema.PAGE && sel.collapsed && next.blocks.any { it.id == block.id && it.richText != null }) {
                Slash.activeQuery(newRaw.substring(0, sel.start.coerceAtMost(newRaw.length)))?.let { block.id to it }
            } else {
                null
            }
            selections = selections + (block.id to sel)
            onStateChange(next)
        },
        onSelection = { sel ->
            selections = selections + (block.id to sel)
            // Moving the cursor ends any bold-for-what-you-type-next from the keyboard bar.
            if (current.typing != null && current.caret != Caret(block.id, sel.start)) onStateChange(current.withCaret(Caret(block.id, sel.start)))
        },
        onEnter = { without, at ->
            slash = null
            val across = range?.takeIf { !current.isEmpty(it) }
            range = null
            if (across != null) {
                val cut = current.deleteRange(across, keepId = block.id)
                onStateChange(cut.caret?.let { cut.splitAt(it) } ?: cut)
            } else {
                onStateChange(current.editText(block.id, without).splitAt(Caret(block.id, at)))
            }
        },
        onMergeBackward = {
            slash = null
            val across = range?.takeIf { !current.isEmpty(it) }
            range = null
            onStateChange(if (across != null) current.deleteRange(across, keepId = block.id) else current.mergeBackward(block.id))
        },
        onTab = { shift -> onStateChange(if (shift) current.outdent(block.id) else current.indent(block.id)) },
        onFocus = { focused ->
            // The keyboard leaving the line it was on puts a cross-line selection down.
            if (focused) focusedId = block.id else if (focusedId == block.id) { focusedId = null; range = null }
        },
    )

    /** Where Shift and [key] take a selection's end at [from]: a letter along, or a line up or down. */
    fun step(from: Caret, key: Key): Caret? {
        val blocks = current.blocks
        val i = blocks.indexOfFirst { it.id == from.blockId }.takeIf { it >= 0 } ?: return null
        val len = blocks[i].richText?.text?.length ?: (blocks[i] as? Block.CodeBlock)?.code?.length ?: 0
        fun lenOf(b: Block) = b.richText?.text?.length ?: (b as? Block.CodeBlock)?.code?.length ?: 0
        return when (key) {
            Key.DirectionRight -> if (from.offset < len) Caret(from.blockId, from.offset + 1) else blocks.getOrNull(i + 1)?.let { Caret(it.id, 0) }
            Key.DirectionLeft -> if (from.offset > 0) Caret(from.blockId, from.offset - 1) else blocks.getOrNull(i - 1)?.let { Caret(it.id, lenOf(it)) }
            else -> {
                // A line up or down from where the selection ends, at the same left edge.
                val g = geometry[from.blockId] ?: return null
                val coords = g.coords?.takeIf { it.isAttached } ?: return null
                val layout = g.layout ?: return null
                val column = area[0]?.takeIf { it.isAttached } ?: return null
                val rect = layout.getCursorRect((from.offset + 1).coerceIn(0, layout.layoutInput.text.length))
                val line = rect.bottom - rect.top
                val y = if (key == Key.DirectionDown) rect.bottom + line * 0.6f else rect.top - line * 0.6f
                val target = column.localPositionOf(coords, Offset(rect.left, y))
                val hitAt = hit(target) ?: return null
                // Past the first or last line: the document's start or end.
                when {
                    hitAt != from -> hitAt
                    key == Key.DirectionDown -> blocks.last().let { Caret(it.id, lenOf(it)) }
                    else -> Caret(blocks.first().id, 0)
                }.takeIf { it != from }
            }
        }
    }

    // Keys for a selection across blocks. Seen before the focused field's own handling, which
    // only knows its own line.
    val rangeKeys = Modifier.onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val cmd = e.isCtrlPressed || e.isMetaPressed
        if (cmd && e.key == Key.A) {
            // The whole document, not just the line with the cursor. One line: the field does it.
            val all = current.selectAllRange() ?: return@onPreviewKeyEvent false
            if (all.anchor.blockId == all.focus.blockId) { range = null; return@onPreviewKeyEvent false }
            range = all
            slash = null
            return@onPreviewKeyEvent true
        }
        // Shift and an arrow: past the line's edge, the selection carries on into the next line.
        if (e.isShiftPressed && !cmd && e.key in STEP_KEYS) {
            val anchor = range?.anchor ?: focusedId?.let { id -> selections[id]?.let { Caret(id, it.start) } } ?: return@onPreviewKeyEvent false
            val from = range?.focus ?: focusedId?.let { id -> selections[id]?.let { Caret(id, it.end) } } ?: return@onPreviewKeyEvent false
            val to = step(from, e.key) ?: return@onPreviewKeyEvent (range != null)
            // Still inside the one line, with no selection across: the field moves it itself.
            if (range == null && to.blockId == from.blockId) return@onPreviewKeyEvent false
            // Back to where it started: just the cursor again.
            range = if (to == anchor) null else BlockRange(anchor, to)
            if (range == null) onStateChange(current.withCaret(to))
            slash = null
            return@onPreviewKeyEvent true
        }
        val across = range?.takeIf { !current.isEmpty(it) } ?: return@onPreviewKeyEvent false
        val keep = focusedId
        when {
            cmd && (e.key == Key.C || e.key == Key.Insert) -> { clipboard.setText(AnnotatedString(current.rangeText(across))); true }
            cmd && e.key == Key.X -> {
                clipboard.setText(AnnotatedString(current.rangeText(across)))
                range = null
                onStateChange(current.deleteRange(across, keepId = keep)); true
            }
            e.key == Key.Backspace || e.key == Key.Delete -> {
                range = null
                onStateChange(current.deleteRange(across, keepId = keep)); true
            }
            e.key == Key.Escape -> { range = null; true }
            e.key in COLLAPSE_KEYS && !e.isShiftPressed -> {
                // Off the selection to the side the arrow points, as in a browser.
                val (start, end) = current.ordered(across) ?: return@onPreviewKeyEvent false
                range = null
                onStateChange(current.withCaret(if (e.key == Key.DirectionLeft || e.key == Key.DirectionUp) start else end)); true
            }
            e.key in COLLAPSE_KEYS || e.key == Key.Tab -> { range = null; false }
            else -> false
        }
    }

    Column((if (scrollable) modifier.imePadding() else modifier).then(rangeKeys).onGloballyPositioned { outer[0] = it }) {
        // Keep the line being typed on screen when the keyboard, toolbar or slash menu shrinks the view.
        // The keyboard too: inside an open folder's list the editor doesn't scroll itself, so as the
        // keyboard rises (and the list shrinks above it) the line is brought back into view.
        val keyboard = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
        LaunchedEffect(viewportHeight, slash, focusedId, state.caret, keyboard) {
            focusedId?.let { bringers[it]?.bringIntoView() }
        }
        // A drag held past the top or bottom of what shows (a note in a folder's list, a long page):
        // the list scrolls that way, a step every frame or so, and the selection follows.
        LaunchedEffect(mouseDown) {
            while (mouseDown) {
                kotlinx.coroutines.delay(32)
                val column = area[0]?.takeIf { it.isAttached } ?: continue
                val from = drag[0] ?: continue
                val pointer = drag[1] ?: continue
                val at = column.windowToLocal(pointer)
                val shown = column.boundsInWindow()
                val y = pointer.y
                val step = when {
                    y > shown.bottom - 8f -> 24f
                    y < shown.top + 8f -> -24f
                    else -> continue
                }
                val target = hit(at.copy(y = at.y + step)) ?: continue
                val g = geometry[target.blockId]?.coords?.takeIf { it.isAttached } ?: continue
                val local = g.localPositionOf(column, at.copy(y = at.y + step))
                bringers[target.blockId]?.bringIntoView(androidx.compose.ui.geometry.Rect(0f, local.y - 4f, 1f, local.y + 28f))
                val anchor = hit(from)
                if (anchor != null && anchor.blockId != target.blockId) range = BlockRange(anchor, target)
            }
        }
        Column(
            Modifier
                .then(if (scrollable) Modifier.weight(1f) else Modifier)
                .fillMaxWidth()
                .onSizeChanged { viewportHeight = it.height }
                // A mouse drag that leaves the line it started on selects across lines, as in a
                // browser. Only watched, never consumed: inside one line the field selects itself.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        var press: Offset? = null
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val change = e.changes.firstOrNull() ?: continue
                            if (change.type != PointerType.Mouse) continue
                            when (e.type) {
                                PointerEventType.Press -> if (e.buttons.isPrimaryPressed) {
                                    // Shift+click in another line: the selection runs from the cursor to there.
                                    val anchor = range?.anchor ?: focusedId?.let { id -> selections[id]?.let { Caret(id, it.start) } }
                                    val target = if (e.keyboardModifiers.pointerShift && anchor != null) hit(change.position) else null
                                    if (anchor != null && target != null && target.blockId != anchor.blockId) {
                                        change.consume()
                                        range = BlockRange(anchor, target)
                                        continue
                                    }
                                    press = change.position
                                    mouseDown = true
                                    range = null
                                }
                                PointerEventType.Move -> {
                                    val from = press
                                    drag[0] = from
                                    drag[1] = area[0]?.takeIf { it.isAttached }?.localToWindow(change.position)
                                    if (from != null && e.buttons.isPrimaryPressed) {
                                        val anchor = hit(from)
                                        val focus = hit(change.position)
                                        range = if (anchor != null && focus != null && anchor.blockId != focus.blockId) BlockRange(anchor, focus) else null
                                    }
                                }
                                PointerEventType.Release -> { press = null; mouseDown = false; drag[0] = null; drag[1] = null }
                            }
                        }
                    }
                }
                .onGloballyPositioned { area[0] = it }
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(contentPadding),
        ) {
            state.blocks.forEachIndexed { index, block ->
                // Blocks 8dp apart, as a blank line reads; one list's items sit tight.
                val previous = state.blocks.getOrNull(index - 1)
                val gap = if (index == 0 || (block is Block.ListItem && previous is Block.ListItem)) 0.dp else NoteText.blockGap
                key(block.id) {
                    val requester = requesters.getOrPut(block.id) { FocusRequester() }
                    val bringer = bringers.getOrPut(block.id) { BringIntoViewRequester() }
                    val caret = state.caret?.takeIf { it.blockId == block.id }?.offset
                    val rowModifier = Modifier.padding(top = gap).bringIntoViewRequester(bringer).fillMaxWidth().testTag("block-$index")
                    when (block) {
                        is Block.Opaque -> Box(
                            rowModifier
                                .border(1.dp, ink.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                .padding(12.dp),
                        ) {
                            Text("This part can't be shown here. It's kept as it is.", color = ink.copy(alpha = 0.6f))
                        }
                        is Block.Divider -> androidx.compose.foundation.layout.Box(rowModifier.padding(vertical = 12.dp).fillMaxWidth().height(1.dp).background(com.iambishistha.omanote.ui.theme.Omanote.colors.line))
                        is Block.ImageBlock -> PageImage(
                            rowModifier, block, host,
                            selected = selectedImage == block.id,
                            onSelect = { selectedImage = if (selectedImage == block.id) null else block.id },
                            onWidth = { w -> onStateChange(current.setImageWidth(block.id, w)) },
                            onDelete = { selectedImage = null; onStateChange(current.removeBlock(block.id)) },
                        )
                        is Block.BookmarkBlock -> LinkCard(rowModifier, block, host)
                        is Block.CodeBlock -> BlockField(
                            blockId = block.id,
                            rich = RichText(block.code),
                            isCode = true,
                            caretOffset = caret,
                            focusRequester = requester,
                            textStyle = body.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                            events = eventsFor(block) { block.code },
                            rangePart = rangeParts[block.id],
                            inRange = liveRange != null,
                            geometry = geometry.getOrPut(block.id) { FieldGeometry() },
                            modifier = rowModifier.background(com.iambishistha.omanote.ui.theme.Omanote.colors.surfaceMuted, RoundedCornerShape(8.dp)).padding(12.dp),
                        )
                        else -> {
                            val rich = block.richText ?: RichText.EMPTY
                            val style = when (block) {
                                is Block.Heading -> when (block.level) {
                                    1 -> body.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                                    2 -> body.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                                    else -> body.copy(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
                                }
                                is Block.Quote -> body.copy(fontStyle = FontStyle.Italic, color = ink.copy(alpha = 0.7f))
                                else -> body
                            }
                            val prefix = when (block) {
                                is Block.ListItem -> if (block.continuation) "" else if (block.ordered) "${numbers[block.id] ?: 1}." else "•"
                                is Block.TodoBlock -> null
                                is Block.Quote -> "│"
                                else -> null
                            }
                            val indent = NoteText.nestIndent * ((block as? Block.ListItem)?.depth ?: 0)
                            val todo = (block as? Block.TodoBlock)?.let { host?.todoFor(it.todoKey) }
                            val todoDone = todo?.status == "done"
                            Row(rowModifier.padding(start = indent)) {
                                if (prefix != null) Text(prefix, style = body, modifier = Modifier.widthIn(min = NoteText.markerMinWidth).padding(end = NoteText.markerGap))
                                if (block is Block.TodoBlock) ChecklistBox(todoDone, enabled = todo != null) { todo?.let { host?.toggle(it) } }
                                Box(Modifier.weight(1f)) {
                                    if (placeholder != null && state.blocks.size == 1 && rich.text.isEmpty()) {
                                        Text(placeholder, style = style.copy(color = com.iambishistha.omanote.ui.theme.Omanote.colors.placeholder))
                                    }
                                    BlockField(
                                        blockId = block.id,
                                        rich = rich,
                                        isCode = false,
                                        caretOffset = caret,
                                        focusRequester = requester,
                                        textStyle = if (todoDone) style.copy(textDecoration = TextDecoration.LineThrough, color = ink.copy(alpha = 0.5f)) else style,
                                        events = eventsFor(block) { rich.text },
                                        modifier = Modifier.fillMaxWidth(),
                                        rangePart = rangeParts[block.id],
                                        inRange = liveRange != null,
                                        geometry = geometry.getOrPut(block.id) { FieldGeometry() },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        slash?.let { (slashBlockId, query) ->
            SlashMenu(
                query = query,
                onPick = { item ->
                    val raw = current.blocks.firstOrNull { it.id == slashBlockId }?.richText?.text.orEmpty()
                    val caretAt = (selections[slashBlockId]?.start ?: raw.length).coerceAtMost(raw.length)
                    val from = (caretAt - query.length - 1).coerceAtLeast(0)
                    slash = null
                    if (item.id == "pageImage" && host != null) {
                        // The block appears once the picked image is stored (the web inserts it after upload).
                        onStateChange(current.editText(slashBlockId, raw.removeRange(from, caretAt)))
                        host.pickImage(slashBlockId)
                        return@SlashMenu
                    }
                    onStateChange(current.editText(slashBlockId, raw.removeRange(from, caretAt)).insertFromSlash(slashBlockId, item.id))
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        val focused = focusedId?.let { id -> state.blocks.firstOrNull { it.id == id } }
        val focusedText = focused?.richText
        val sel = focused?.let { selections[it.id] } ?: TextRange(0)
        val reported = focused?.let { EditorFocus(it.id, sel) }
        androidx.compose.runtime.SideEffect { onFocus?.invoke(reported) }
        // The mark buttons, only while text is selected (on a phone a page has its keyboard bar instead,
        // drawn by the page). Selecting words is how a note reaches bold, links and the rest.
        val target: BlockRange? = liveRange ?: if (focused != null && focusedText != null && !sel.collapsed) {
            BlockRange(Caret(focused.id, sel.min), Caret(focused.id, sel.max))
        } else {
            null
        }
        // A page on a computer too: it has no keyboard bar there.
        if ((state.schema == Schema.NOTE || com.iambishistha.omanote.platform.isDesktop) && target != null && linkFor == null) {
            val active = state.marksAcross(target)
            val toggle = { type: String -> onStateChange(current.toggleMarkAcross(target, PmMark(type))) }
            if (com.iambishistha.omanote.platform.isDesktop) {
                // Over the selection, as Notion's; it waits for the mouse to let go.
                val box = selectionBox(target, state, geometry, outer[0])
                if (!mouseDown && box != null) FloatingMarkToolbar(state.schema, active, box, onToggle = toggle, onAskLink = { linkFor = target })
            } else {
                MarkToolbar(state.schema, active, onToggle = toggle, onAskLink = { linkFor = target })
            }
        }
    }
    linkFor?.let { at ->
        LinkDialog { url ->
            linkFor = null
            val end = current.ordered(at)?.second
            val linked = if (url != null) current.toggleMarkAcross(at, PmMark("link", JsonObject(mapOf("href" to JsonPrimitive(url))))) else current
            // Back to the text, just after what was linked.
            onStateChange(if (end != null) linked.withCaret(end) else linked)
        }
    }
}


/**
 * The first line of [range]'s text, in [into]'s pixels: where the floating toolbar sits. Null
 * while a field it needs isn't laid out.
 */
private fun selectionBox(range: BlockRange, state: EditorState, geometry: Map<String, FieldGeometry>, into: androidx.compose.ui.layout.LayoutCoordinates?): androidx.compose.ui.unit.IntRect? {
    val parent = into?.takeIf { it.isAttached } ?: return null
    val (start, end) = state.ordered(range) ?: return null
    val g = geometry[start.blockId] ?: return null
    val coords = g.coords?.takeIf { it.isAttached } ?: return null
    val layout = g.layout ?: return null
    // Field offsets lead with the sentinel.
    val textLength = layout.layoutInput.text.length
    val from = (start.offset + 1).coerceAtMost(textLength)
    val line = layout.getLineForOffset(from)
    val left = layout.getHorizontalPosition(from, usePrimaryDirection = true)
    val to = (end.offset + 1).coerceAtMost(textLength)
    val right = if (end.blockId == start.blockId && layout.getLineForOffset(to) == line) layout.getHorizontalPosition(to, usePrimaryDirection = true) else layout.getLineRight(line)
    val topLeft = parent.localPositionOf(coords, Offset(minOf(left, right), layout.getLineTop(line)))
    val bottomRight = parent.localPositionOf(coords, Offset(maxOf(left, right), layout.getLineBottom(line)))
    return androidx.compose.ui.unit.IntRect(topLeft.x.toInt(), topLeft.y.toInt(), bottomRight.x.toInt(), bottomRight.y.toInt())
}

private val STEP_KEYS = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)
private val COLLAPSE_KEYS = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.MoveHome, Key.MoveEnd)

/** The block with the cursor in a [BlockEditor], and its selection (collapsed: just a cursor). */
data class EditorFocus(val blockId: String, val selection: TextRange)

/** A bare URL arriving whole on an empty line (a paste), normalised; typing one character at a time never matches. */
internal fun pastedLink(raw: String): String? {
    val t = raw.trim()
    if (t.length < 4 || t.any { it.isWhitespace() }) return null
    if (!t.startsWith("http://") && !t.startsWith("https://") && !t.startsWith("www.")) return null
    return normalizeLinkUrl(t)
}

/** PageTodoNode's box: the todo row's status; a block not saved yet has no row and does nothing. */
@Composable
private fun ChecklistBox(checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .padding(top = 2.dp, end = 8.dp)
            .size(20.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (checked) ink else Color.Transparent)
            .border(1.5.dp, ink.copy(alpha = if (checked) 1f else 0.4f), RoundedCornerShape(5.dp))
            .semantics {
                contentDescription = "Checklist item"
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
            .clickable(enabled = enabled, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(Phosphor.Check, contentDescription = null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(14.dp))
    }
}

private fun hostnameOf(url: String): String = runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull() ?: url

/** PageBookmarkNode: the link's card. Until plan 6 fills previews in it shows the host, as the web does before the row lands. */
@Composable
private fun LinkCard(modifier: Modifier, block: Block.BookmarkBlock, host: PageBlockHost?) {
    val ink = MaterialTheme.colorScheme.onSurface
    val bookmark = host?.bookmarkFor(block.bookmarkKey)
    if (bookmark != null) {
        // The row has landed: the full card (PageBookmarkNode's BookmarkCard, canvas surface).
        Box(modifier.padding(vertical = 8.dp)) { BookmarkCard(bookmark, categoryName = null, onEdit = null, onDelete = null) }
        return
    }
    val title: String? = null
    Row(
        modifier
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, ink.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
            .clickable { host?.openUrl(block.url) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Phosphor.LinkSimple, contentDescription = null, tint = ink.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            if (title != null) Text(title, color = ink, fontSize = 14.sp, maxLines = 1)
            Text(hostnameOf(block.url), color = ink.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 1)
        }
    }
}

/**
 * PageImageNode: the stored image, or the web's broken state when its file is gone. Tap it to
 * select it: a ring, a delete button, and a corner handle that drags its width (120 to 720dp,
 * never wider than the page); tap again to put it down.
 */
@Composable
private fun PageImage(
    modifier: Modifier,
    block: Block.ImageBlock,
    host: PageBlockHost?,
    selected: Boolean = false,
    onSelect: () -> Unit = {},
    onWidth: (Int?) -> Unit = {},
    onDelete: () -> Unit = {},
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val file = block.objectKey?.let { host?.imageFile(it) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    if (file != null) {
        androidx.compose.foundation.layout.BoxWithConstraints(modifier.padding(vertical = 8.dp)) {
            val maxDp = maxWidth.value.toInt()
            // While dragging, the width follows the finger; it's saved when the drag ends.
            var dragging by remember { mutableStateOf<Float?>(null) }
            val shown = (dragging ?: block.width?.toFloat())?.coerceIn(IMAGE_MIN_WIDTH.toFloat(), maxDp.toFloat())
            Box(
                Modifier
                    .then(if (shown != null) Modifier.width(shown.dp) else Modifier.fillMaxWidth())
                    .clip(RoundedCornerShape(12.dp))
                    .then(if (selected) Modifier.border(2.dp, ink, RoundedCornerShape(12.dp)) else Modifier)
                    .clickable(onClickLabel = if (selected) "Done with image" else "Edit image", onClick = onSelect)
                    .testTag("page-image"),
            ) {
                RemoteImage(model = file, contentDescription = block.alt, modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                if (selected) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(8.dp).size(32.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable(onClickLabel = "Delete image", onClick = onDelete)
                            .semantics { contentDescription = "Delete image" },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Phosphor.Trash, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(6.dp).size(28.dp)
                            .semantics {
                                contentDescription = "Resize image"
                                // For whoever can't drag it.
                                fun by(step: Int): Boolean {
                                    val w = ((shown ?: maxDp.toFloat()).toInt() + step).coerceAtLeast(IMAGE_MIN_WIDTH)
                                    onWidth(if (w >= maxDp) null else w)
                                    return true
                                }
                                customActions = listOf(CustomAccessibilityAction("Make the image smaller") { by(-IMAGE_STEP) }, CustomAccessibilityAction("Make the image larger") { by(IMAGE_STEP) })
                            }
                            .pointerInput(maxDp) {
                                detectHorizontalDragGestures(
                                    onDragStart = { dragging = shown ?: maxDp.toFloat() },
                                    onDragEnd = {
                                        val w = dragging?.toInt()
                                        dragging = null
                                        // Dragged out to the page's width: back to "as wide as the page".
                                        onWidth(if (w == null || w >= maxDp) null else w)
                                    },
                                    onDragCancel = { dragging = null },
                                ) { _, dx -> dragging = ((dragging ?: maxDp.toFloat()) + with(density) { dx.toDp().value }).coerceIn(IMAGE_MIN_WIDTH.toFloat(), maxDp.toFloat()) }
                            },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(16.dp).clip(CircleShape).background(Color.White).border(2.dp, Color.Black.copy(alpha = 0.55f), CircleShape)) }
                }
            }
        }
    } else {
        Row(
            modifier.padding(vertical = 8.dp).height(160.dp).clip(RoundedCornerShape(12.dp)).background(ink.copy(alpha = 0.06f)),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Phosphor.ImageBroken, contentDescription = null, tint = ink.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
            Text("This image couldn’t be loaded", color = ink.copy(alpha = 0.5f), fontSize = 14.sp)
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable(onClickLabel = "Delete image", onClick = onDelete).semantics { contentDescription = "Delete image" },
                contentAlignment = Alignment.Center,
            ) { Icon(Phosphor.Trash, contentDescription = null, tint = ink.copy(alpha = 0.5f), modifier = Modifier.size(16.dp)) }
        }
    }
}

/** How much "Make the image larger" adds. */
private const val IMAGE_STEP = 40
