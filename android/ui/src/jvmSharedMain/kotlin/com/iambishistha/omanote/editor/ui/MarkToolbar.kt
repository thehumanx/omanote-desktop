package com.iambishistha.omanote.editor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.ui.components.HoverTip
import com.iambishistha.omanote.ui.components.TipPlacement
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius

private data class MarkButton(val type: String, val label: String, val icon: ImageVector)

/** The keyboard bar's names and icons (KeyboardBar.kt), so a mark looks the same everywhere. */
private val PAGE_MARKS = listOf(
    MarkButton("bold", "Bold", Phosphor.TextB),
    MarkButton("italic", "Italic", Phosphor.TextItalic),
    MarkButton("strike", "Strikethrough", Phosphor.TextStrikethrough),
    MarkButton("underline", "Underline", Phosphor.TextUnderline),
    MarkButton("code", "Inline code", Phosphor.Code),
    MarkButton("link", "Link", Phosphor.LinkSimple),
)

/** Note bodies are Markdown, which has no underline (the web drops it on save). */
private val NOTE_MARKS = PAGE_MARKS.filter { it.type != "underline" }

/** Room around the bar for its shadow, inside the popup. */
private val SHADOW_ROOM = 12.dp

/**
 * The mark buttons in a small bar that floats just over the selected text, as Notion's does, and
 * under it when there's no room above. It covers nothing it formats and never moves the text.
 * [selection] is the selected text's box (its first line) in the caller's layout, in pixels.
 * Clicks never take the keyboard from the text.
 */
@Composable
fun FloatingMarkToolbar(schema: Schema, active: Set<String>, selection: IntRect, onToggle: (type: String) -> Unit, onAskLink: () -> Unit, onOpenLink: (() -> Unit)? = null) {
    val density = LocalDensity.current
    val provider = remember(selection, density) {
        with(density) { OverSelection(selection, gap = 6.dp.roundToPx(), inset = SHADOW_ROOM.roundToPx()) }
    }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(FADE_MS)) }
    Popup(popupPositionProvider = provider) {
        com.iambishistha.omanote.ui.theme.OverlayColors {
            val c = Omanote.colors
            val shape = RoundedCornerShape(Radius.xl)
            Row(
                Modifier
                    .padding(SHADOW_ROOM)
                    .graphicsLayer { alpha = fade.value }
                    // shadow-soft, as the # and : pickers' dropdown.
                    .shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.16f))
                    .clip(shape)
                    .background(c.surface)
                    .border(1.dp, c.line, shape)
                    .padding(4.dp)
                    .testTag("mark-toolbar"),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                (if (schema == Schema.NOTE) NOTE_MARKS else PAGE_MARKS).forEach { mark ->
                    FloatingButton(mark, pressed = mark.type in active) {
                        if (mark.type == "link" && "link" !in active) onAskLink() else onToggle(mark.type)
                    }
                }
                onOpenLink?.let { FloatingButton(MarkButton("open-link", "Open link", Phosphor.ArrowSquareOut), pressed = false, onClick = it) }
            }
        }
    }
}

@Composable
private fun FloatingButton(mark: MarkButton, pressed: Boolean, onClick: () -> Unit) {
    val c = Omanote.colors
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier
            .testTag("mark-${mark.type}")
            .size(32.dp)
            .clip(RoundedCornerShape(Radius.lg))
            .background(if (pressed || hovered) c.surfaceMuted else Color.Transparent)
            .hoverable(hover)
            // A click mustn't take the keyboard from the text it formats.
            .focusProperties { canFocus = false }
            .clickable(interactionSource = hover, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = mark.label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(mark.icon, contentDescription = null, tint = if (pressed) c.ink else c.inkMuted, modifier = Modifier.size(18.dp))
        // Over the button: under it would cover the text being formatted.
        HoverTip(mark.label, hovered, placement = TipPlacement.Above)
    }
}

/** Centred over [selection], kept inside the window; under it when the bar doesn't fit above. */
private class OverSelection(private val selection: IntRect, private val gap: Int, private val inset: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val bar = IntSize(popupContentSize.width - 2 * inset, popupContentSize.height - 2 * inset)
        val sel = selection.translate(anchorBounds.left, anchorBounds.top)
        // Over the selection's middle, but inside the editor (a page beside the canvas mustn't have
        // its buttons hang over the canvas), and inside the window.
        val inEditor = if (anchorBounds.width >= bar.width) (sel.center.x - bar.width / 2).coerceIn(anchorBounds.left, anchorBounds.right - bar.width) else sel.center.x - bar.width / 2
        val x = inEditor.coerceIn(0, (windowSize.width - bar.width).coerceAtLeast(0))
        val above = sel.top - gap - bar.height
        val y = if (above >= 0) above else (sel.bottom + gap).coerceAtMost((windowSize.height - bar.height).coerceAtLeast(0))
        return IntOffset(x - inset, y - inset)
    }
}

private const val FADE_MS = 120

/** Mark buttons in a row (a phone, where the system's own copy and paste bar floats over the selection). */
@Composable
fun MarkToolbar(schema: Schema, active: Set<String>, onToggle: (type: String) -> Unit, onAskLink: () -> Unit, onOpenLink: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val c = Omanote.colors
    Box(modifier.fillMaxWidth().background(c.surfaceRaised).testTag("mark-toolbar")) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            (if (schema == Schema.NOTE) NOTE_MARKS else PAGE_MARKS).forEach { mark ->
                val label = when (mark.type) { "bold" -> "B"; "italic" -> "I"; "strike" -> "S"; "underline" -> "U"; "code" -> "</>"; else -> "Link" }
                Box(
                    Modifier
                        .testTag("mark-${mark.type}")
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .focusProperties { canFocus = false }
                        .clickable(role = Role.Button) { if (mark.type == "link" && "link" !in active) onAskLink() else onToggle(mark.type) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (mark.type in active) c.ink else c.inkMuted, fontWeight = if (mark.type in active) FontWeight.Bold else FontWeight.Normal)
                }
            }
            onOpenLink?.let { open ->
                Box(
                    Modifier.testTag("mark-open-link").heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).focusProperties { canFocus = false }
                        .clickable(role = Role.Button, onClick = open).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Open link", color = c.inkMuted) }
            }
        }
    }
}

/**
 * Asks for a link's address; [onDone] gets it, or null when cancelled. Held by the editor, not
 * the toolbar: its field takes the keyboard, which puts the toolbar away. With [askText], also for
 * the words to show, for when none are selected.
 */
@Composable
internal fun LinkDialog(askText: Boolean = false, onDone: (url: String?, text: String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val add = {
        val address = com.iambishistha.omanote.domain.normalizeLinkUrl(url)
        if (address == null) wrong = true else onDone(address, label.trim().ifEmpty { url.trim() })
    }
    com.iambishistha.omanote.ui.components.ConfirmDialog(
        title = "Add a link",
        message = "",
        actions = listOf(
            com.iambishistha.omanote.ui.components.DialogAction("Cancel", com.iambishistha.omanote.ui.components.ButtonVariant.Soft) { onDone(null, "") },
            com.iambishistha.omanote.ui.components.DialogAction("Add", com.iambishistha.omanote.ui.components.ButtonVariant.Default, tag = "link-confirm") { add() },
        ),
        onDismiss = { onDone(null, "") },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            com.iambishistha.omanote.ui.components.OField(
                url, { url = it; wrong = false }, Modifier.testTag("link-url"), placeholder = "Paste a link", description = "Link",
                error = if (wrong) "Add a web address, like omanote.com" else "",
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }),
            )
            if (askText) com.iambishistha.omanote.ui.components.OField(label, { label = it }, Modifier.testTag("link-text"), placeholder = "Text to show", description = "Text to show")
        }
    }
}
