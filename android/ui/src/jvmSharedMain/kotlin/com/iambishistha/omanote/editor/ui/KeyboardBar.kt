package com.iambishistha.omanote.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.Caret
import com.iambishistha.omanote.editor.model.EditorState
import com.iambishistha.omanote.editor.model.kindOf
import com.iambishistha.omanote.editor.model.richText
import com.iambishistha.omanote.editor.pm.PmMark
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** "Turn into": the kinds a line can become, as "/" menu ids. */
private val TURN_INTO = listOf(
    "paragraph" to "Text", "heading1" to "Heading 1", "heading2" to "Heading 2", "heading3" to "Heading 3",
    "pageTodo" to "To-do", "bulletList" to "Bulleted list", "orderedList" to "Numbered list",
    "blockquote" to "Quote", "codeBlock" to "Code",
)

private val MARKS = listOf(
    Triple("bold", "Bold", Phosphor.TextB), Triple("italic", "Italic", Phosphor.TextItalic),
    Triple("underline", "Underline", Phosphor.TextUnderline), Triple("strike", "Strikethrough", Phosphor.TextStrikethrough),
    Triple("code", "Inline code", Phosphor.Code),
)

private enum class Panel { ADD, TURN }

/**
 * A page's bar on top of the keyboard (spec 2026-11-19-android-page-keyboard-bar): add a block,
 * turn the line into another kind, marks, to-do, indent, image, undo and redo, and hide the
 * keyboard. Its two lists open above it in the same window, so the keyboard stays up.
 */
@Composable
fun KeyboardBar(
    state: EditorState,
    focus: EditorFocus,
    onChange: (EditorState) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPickImage: (blockId: String) -> Unit,
    onHideKeyboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Omanote.colors
    val block = state.blocks.firstOrNull { it.id == focus.blockId } ?: return
    val id = block.id
    val sel = focus.selection
    val text = block.richText
    var panel by remember { mutableStateOf<Panel?>(null) }
    var askLink by remember { mutableStateOf(false) }
    val active: Set<String> = when {
        text == null -> emptySet()
        sel.collapsed -> state.typingMarksAt(id, sel.start)
        else -> text.marksAt(sel.min, sel.max)
    }
    fun mark(type: String) {
        if (text == null) return
        onChange(if (sel.collapsed) state.toggleTypingMark(id, sel.start, PmMark(type)) else state.toggleMark(id, sel.min, sel.max, PmMark(type)))
    }

    Column(modifier.fillMaxWidth().testTag("keyboard-bar")) {
        panel?.let { open ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 248.dp)
                    // Raised off the page it covers, which is the same colour.
                    .shadow(12.dp, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(c.surfaceRaised)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
            ) {
                Text(if (open == Panel.TURN) "Turn into" else "Add below", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = c.inkFaint, fontSize = 12.sp)
                if (open == Panel.TURN) {
                    val now = kindOf(block)
                    for ((kind, label) in TURN_INTO) PanelRow(label, selected = kind == now) { panel = null; onChange(state.turnInto(id, kind)) }
                } else {
                    for (item in Slash.COMMANDS.filter { it.id != "paragraph" }) PanelRow(item.label) {
                        panel = null
                        if (item.id == "pageImage") onPickImage(id) else onChange(state.insertFromSlash(id, item.id))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Row(Modifier.fillMaxWidth().height(48.dp).background(c.surfaceRaised), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                BarButton(Phosphor.Plus, "Add a block", pressed = panel == Panel.ADD) { panel = if (panel == Panel.ADD) null else Panel.ADD }
                BarButton(Phosphor.TextT, "Turn into", pressed = panel == Panel.TURN) { panel = if (panel == Panel.TURN) null else Panel.TURN }
                Rule()
                for ((type, label, icon) in MARKS) BarButton(icon, label, pressed = type in active, enabled = text != null) { panel = null; mark(type) }
                BarButton(Phosphor.LinkSimple, "Link", pressed = "link" in active, enabled = text != null) { panel = null; askLink = true }
                Rule()
                BarButton(Phosphor.CheckSquare, "To-do", pressed = block is Block.TodoBlock, enabled = kindOf(block) != null) { panel = null; onChange(state.toggleTodo(id)) }
                if (block is Block.ListItem) {
                    BarButton(Phosphor.TextOutdent, "Outdent") { onChange(state.outdent(id)) }
                    BarButton(Phosphor.TextIndent, "Indent") { onChange(state.indent(id)) }
                }
                BarButton(Phosphor.Image, "Add a photo") { panel = null; onPickImage(id) }
                Rule()
                BarButton(Phosphor.ArrowUUpLeft, "Undo", enabled = canUndo) { panel = null; onUndo() }
                BarButton(Phosphor.ArrowUUpRight, "Redo", enabled = canRedo) { panel = null; onRedo() }
            }
            Box(Modifier.width(1.dp).height(24.dp).background(c.line))
            BarButton(Phosphor.CaretDown, "Hide keyboard") { panel = null; onHideKeyboard() }
        }
    }

    if (askLink && text != null) {
        var url by remember { mutableStateOf("https://") }
        var label by remember { mutableStateOf("") }
        val withText = sel.collapsed
        com.iambishistha.omanote.ui.components.ConfirmDialog(
            title = "Add a link",
            message = "",
            actions = listOf(
                com.iambishistha.omanote.ui.components.DialogAction("Cancel", com.iambishistha.omanote.ui.components.ButtonVariant.Soft) { askLink = false },
                com.iambishistha.omanote.ui.components.DialogAction("Add", com.iambishistha.omanote.ui.components.ButtonVariant.Default, tag = "link-confirm") {
                    askLink = false
                    val href = url.trim()
                    val link = PmMark("link", JsonObject(mapOf("href" to JsonPrimitive(href))))
                    if (!withText) {
                        onChange(state.toggleMark(id, sel.min, sel.max, link))
                    } else {
                        // Nothing selected: the text to show goes in at the cursor, as a link.
                        val shown = label.trim().ifEmpty { href }
                        val at = sel.start.coerceIn(0, text.text.length)
                        val inserted = state.editText(id, text.text.substring(0, at) + shown + text.text.substring(at))
                        onChange(inserted.toggleMark(id, at, at + shown.length, link).withCaret(Caret(id, at + shown.length)))
                    }
                },
            ),
            onDismiss = { askLink = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.iambishistha.omanote.ui.components.OField(url, { url = it }, Modifier.testTag("link-url"), placeholder = "Paste a link", description = "Link")
                if (withText) com.iambishistha.omanote.ui.components.OField(label, { label = it }, Modifier.testTag("link-text"), placeholder = "Text to show", description = "Text to show")
            }
        }
    }
}

/** One of the bar's buttons: a 48dp target, a spoken label, a muted fill while it's on. */
@Composable
private fun BarButton(icon: ImageVector, label: String, pressed: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Omanote.colors
    Box(
        Modifier
            .size(48.dp)
            .semantics { contentDescription = label; selected = pressed }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(if (pressed) c.surfaceMuted else androidx.compose.ui.graphics.Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (!enabled) c.lineStrong else if (pressed) c.ink else c.inkMuted, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun Rule() = Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp).background(Omanote.colors.line))

/** A row in the bar's lists: 48dp tall, ticked when it's the line's current kind. */
@Composable
private fun PanelRow(label: String, selected: Boolean = false, onClick: () -> Unit) {
    val c = Omanote.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = c.ink, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        if (selected) Icon(Phosphor.Check, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp))
    }
}
