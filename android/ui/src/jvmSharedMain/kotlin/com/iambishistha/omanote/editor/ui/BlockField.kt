package com.iambishistha.omanote.editor.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawBehind
import com.iambishistha.omanote.platform.typing
import com.iambishistha.omanote.ui.components.suggestionKeys
import com.iambishistha.omanote.ui.components.styleHashtag
import com.iambishistha.omanote.ui.components.tagBackgrounds
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import com.iambishistha.omanote.editor.model.RichText

/**
 * Leads every field's value. Most soft keyboards send no key event for Backspace at the very
 * start of a field, so the editor can't see it; with this in front, that Backspace deletes the
 * sentinel instead, which the field reports as an edit. Offsets in callbacks exclude it.
 */
const val SENTINEL = '​'


/** A field's own selection while the editor draws a cross-block one instead. */
private val NO_SELECTION = TextSelectionColors(handleColor = Color.Transparent, backgroundColor = Color.Transparent)

private val ARROWS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

/** What [newRaw] has in place of [over] in [raw]; null when more than that changed, or nothing came in. */
internal fun insertedOver(raw: String, over: TextRange, newRaw: String): String? {
    if (over.max > raw.length) return null
    val before = raw.substring(0, over.min)
    val after = raw.substring(over.max)
    if (newRaw.length <= before.length + after.length || !newRaw.startsWith(before) || !newRaw.endsWith(after)) return null
    return newRaw.substring(before.length, newRaw.length - after.length)
}

/** Callbacks a [BlockField] raises, all in sentinel-free offsets. */
class FieldEvents(
    val onEdit: (raw: String, selection: TextRange) -> Unit,
    val onSelection: (selection: TextRange) -> Unit,
    val onEnter: (rawWithoutNewline: String, at: Int) -> Unit,
    val onMergeBackward: () -> Unit,
    /** Delete at the end of the line. */
    val onMergeForward: () -> Unit,
    /** A web address pasted over [selection] (this line's selected text): true when it became that text's link. */
    val onPasteLink: (selection: TextRange, raw: String) -> Boolean,
    /** [text] put in over [selection] in one go: true when it was taken as lines or copied formatting. */
    val onPaste: (selection: TextRange, text: String) -> Boolean,
    /** An arrow at the line's edge, the cursor [x] pixels across: true when it moved to another line. */
    val onStepOut: (key: Key, x: Float) -> Boolean,
    val onTab: (shift: Boolean, selection: TextRange) -> Unit,
    val onFocus: (focused: Boolean) -> Unit,
)

/**
 * Where a field's text sits on screen, for the editor to turn a mouse position into a block and
 * offset when a selection crosses blocks. Plain holders, not state: nothing redraws from them.
 */
class FieldGeometry {
    var coords: LayoutCoordinates? = null
    var layout: TextLayoutResult? = null
}

/**
 * One block's editable text. [rich] carries marks for text blocks; code blocks pass plain text and `isCode`.
 * [rangePart] is this block's share of a selection that crosses blocks ([BlockRange]); while one
 * is up ([inRange]), the editor draws every block's share and the field's own selection and
 * cursor are hidden, so nothing shows twice.
 */
@Composable
fun BlockField(
    blockId: String,
    rich: RichText,
    isCode: Boolean,
    caretOffset: Int?,
    focusRequester: FocusRequester,
    textStyle: TextStyle,
    events: FieldEvents,
    modifier: Modifier = Modifier,
    rangePart: TextRange? = null,
    inRange: Boolean = false,
    geometry: FieldGeometry? = null,
) {
    val raw = rich.text
    val full = SENTINEL + raw
    var selection by remember(blockId) { mutableStateOf(TextRange(full.length)) }
    var composition by remember(blockId) { mutableStateOf<TextRange?>(null) }
    // Apply a caret move from the editor in the same composition that shows the new text. Doing
    // it later (in an effect) left one frame where a key typed after a merge used the old caret.
    val caretSeen = remember(blockId) { arrayOfNulls<Int>(1) }
    // What this field last reported: the editor handing the same back isn't a move, and treating it as
    // one dropped the word a keyboard was composing (Japanese, Chinese, suggestions) at every letter.
    val reported = remember(blockId) { arrayOfNulls<Pair<String, Int>>(1) }
    if (caretOffset != caretSeen[0]) {
        caretSeen[0] = caretOffset
        val own = caretOffset != null && reported[0] == raw to caretOffset
        reported[0] = null
        if (caretOffset != null && !own) {
            selection = TextRange(caretOffset.coerceIn(0, raw.length) + 1)
            composition = null
        }
    }
    val value = TextFieldValue(
        full,
        TextRange(selection.start.coerceIn(1, full.length), selection.end.coerceIn(1, full.length)),
        composition?.takeIf { it.max <= full.length && it.min >= 1 },
    )

    LaunchedEffect(caretOffset) {
        if (caretOffset != null) focusRequester.requestFocus()
    }

    var focused by remember(blockId) { mutableStateOf(false) }
    val suggestKeys = com.iambishistha.omanote.ui.components.rememberSuggestionKeys()
    val tagLayout = com.iambishistha.omanote.ui.components.rememberTagLayout()
    val selectionColors = LocalTextSelectionColors.current

    /** True when the editor took what came in over [over] as a paste, so the field changes nothing itself. */
    fun pastedOver(over: TextRange, newRaw: String): Boolean {
        // An address over selected words is their link, wherever it was copied.
        val linked = !over.collapsed && events.onPasteLink(over, newRaw)
        if (linked) selection = TextRange(over.max + 1)
        val taken = linked || insertedOver(raw, over, newRaw)?.let { events.onPaste(over, it) } == true
        if (taken) composition = null
        return taken
    }

    androidx.compose.foundation.layout.Box(modifier) {
    CompositionLocalProvider(LocalTextSelectionColors provides if (inRange) NO_SELECTION else selectionColors) {
    BasicTextField(
        value = value,
        onValueChange = { new ->
            if (!new.text.startsWith(SENTINEL)) {
                composition = null
                events.onMergeBackward()
                return@BasicTextField
            }
            val newRaw = new.text.substring(1)
            val before = TextRange(value.selection.min - 1, value.selection.max - 1)
            if (!isCode && !inRange && pastedOver(before, newRaw)) return@BasicTextField
            val rawSel = TextRange((new.selection.start - 1).coerceAtLeast(0), (new.selection.end - 1).coerceAtLeast(0))
            selection = TextRange(new.selection.start.coerceAtLeast(1), new.selection.end.coerceAtLeast(1))
            composition = new.composition
            if (newRaw == raw) {
                events.onSelection(rawSel)
                return@BasicTextField
            }
            if (!isCode && newRaw.count { it == '\n' } == raw.count { it == '\n' } + 1) {
                var p = 0
                while (p < raw.length && p < newRaw.length && raw[p] == newRaw[p]) p++
                if (p < newRaw.length && newRaw[p] == '\n') {
                    composition = null
                    events.onEnter(newRaw.removeRange(p, p + 1), p)
                    return@BasicTextField
                }
            }
            reported[0] = newRaw to rawSel.start
            events.onEdit(newRaw, rawSel)
        },
        textStyle = textStyle,
        cursorBrush = if (inRange) SolidColor(Color.Transparent) else SolidColor(textStyle.color.takeIf { it != Color.Unspecified } ?: Color.Black),
        visualTransformation = com.iambishistha.omanote.ui.theme.Omanote.colors.let { c ->
            val rangeBg = selectionColors.backgroundColor
            val dark = com.iambishistha.omanote.ui.theme.Omanote.dark
            remember(rich, c.infoInk, c.surfaceMuted, rangePart, rangeBg, dark) { MarksTransformation(rich, link = c.infoInk, codeBg = c.surfaceMuted, range = rangePart, rangeBg = rangeBg, dark = dark) }
        },
        onTextLayout = { geometry?.layout = it; tagLayout.onLayout(it) },
        modifier = Modifier.typing().suggestionKeys(suggestKeys).fillMaxWidth().tagBackgrounds(tagLayout)
            // A blank line inside a selection across lines: a sliver of the highlight, as a browser
            // shows one, so the selection doesn't look broken where the line is empty.
            .drawBehind {
                val layout = tagLayout.result
                if (inRange && rangePart != null && raw.isEmpty() && layout != null && layout.lineCount > 0) {
                    drawRect(selectionColors.backgroundColor, androidx.compose.ui.geometry.Offset(0f, layout.getLineTop(0)), androidx.compose.ui.geometry.Size(6.dp.toPx(), layout.getLineBottom(0) - layout.getLineTop(0)))
                }
            }
            .onGloballyPositioned { geometry?.coords = it }
            .focusRequester(focusRequester)
            .onFocusChanged {
                focused = it.isFocused
                events.onFocus(it.isFocused)
                // Where the cursor already is, which only a change would report otherwise (Shift+arrows start from it).
                if (it.isFocused) events.onSelection(TextRange((selection.start - 1).coerceAtLeast(0), (selection.end - 1).coerceAtLeast(0)))
            }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val collapsed = value.selection.collapsed
                when {
                    e.key == Key.Backspace && collapsed && value.selection.start <= 1 -> {
                        events.onMergeBackward(); true
                    }
                    // Each line is its own field, which has nothing after its end to delete.
                    e.key == Key.Delete && !e.isShiftPressed && collapsed && value.selection.end >= full.length -> {
                        events.onMergeForward(); true
                    }
                    e.key == Key.Enter && e.isShiftPressed && !isCode -> {
                        // Hard break, as Shift+Enter does on the web.
                        val at = value.selection.min - 1
                        val newRaw = raw.substring(0, at) + "\n" + raw.substring(value.selection.max - 1)
                        selection = TextRange(at + 2)
                        events.onEdit(newRaw, TextRange(at + 1)); true
                    }
                    e.key == Key.Tab -> {
                        events.onTab(e.isShiftPressed, TextRange(value.selection.min - 1, value.selection.max - 1)); true
                    }
                    // Each line is its own field: at its edge an arrow goes on into the next one.
                    e.key in ARROWS && collapsed && !e.isShiftPressed && !e.isAltPressed && !e.isMetaPressed -> {
                        val layout = tagLayout.result ?: return@onPreviewKeyEvent false
                        val at = value.selection.start.coerceAtMost(layout.layoutInput.text.length)
                        val line = layout.getLineForOffset(at)
                        val edge = when (e.key) {
                            Key.DirectionUp -> line == 0
                            Key.DirectionDown -> line == layout.lineCount - 1
                            Key.DirectionLeft -> value.selection.start <= 1
                            else -> value.selection.start >= full.length
                        }
                        edge && events.onStepOut(e.key, layout.getHorizontalPosition(at, usePrimaryDirection = true))
                    }
                    else -> false
                }
            }
            .testTag("field-$blockId"),
    )
    }
    // The `#` and `:` pickers (useTiptapHashtagPicker / useTiptapEmojiPicker), on the text without the sentinel.
    if (focused && !isCode) {
        val rawValue = TextFieldValue(raw, TextRange(value.selection.start - 1, value.selection.end - 1))
        com.iambishistha.omanote.ui.components.TextSuggestions(rawValue, suggestKeys) { picked ->
            selection = TextRange(picked.selection.start + 1)
            composition = null
            events.onEdit(picked.text, picked.selection)
        }
    }
    }
}

/** Draws marks and hashtags over the sentinel-prefixed text without changing offsets. */
/** [link] and [codeBg] come from the theme, so they read in dark mode and over a scene. */
private class MarksTransformation(
    private val rich: RichText,
    private val link: Color,
    private val codeBg: Color,
    private val range: TextRange? = null,
    private val rangeBg: Color = Color.Transparent,
    private val dark: Boolean = false,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val len = text.length
        val styled = AnnotatedString.Builder(text.text).apply {
            fun style(s: SpanStyle, start: Int, end: Int) {
                val a = (start + 1).coerceIn(0, len)
                val b = (end + 1).coerceIn(0, len)
                if (b > a) addStyle(s, a, b)
            }
            rich.spans.forEach { span ->
                when (span.mark.type) {
                    "bold" -> style(SpanStyle(fontWeight = FontWeight.Bold), span.start, span.end)
                    "italic" -> style(SpanStyle(fontStyle = FontStyle.Italic), span.start, span.end)
                    "strike" -> style(SpanStyle(textDecoration = TextDecoration.LineThrough), span.start, span.end)
                    "underline" -> style(SpanStyle(textDecoration = TextDecoration.Underline), span.start, span.end)
                    "code" -> style(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg), span.start, span.end)
                    "link" -> style(SpanStyle(color = link, textDecoration = TextDecoration.Underline), span.start, span.end)
                }
            }
            // Each tag in its own colours, as a saved note shows it; the field's tagBackgrounds draws the rounded wash.
            rich.hashtagRanges().forEach { r ->
                val a = (r.first + 1).coerceIn(0, len)
                val b = (r.last + 2).coerceIn(0, len)
                if (b > a + 1) styleHashtag(text.text.substring(a + 1, b), a, b, dark)
            }
            range?.let { style(SpanStyle(background = rangeBg), it.min, it.max) }
        }.toAnnotatedString()
        return TransformedText(styled, OffsetMapping.Identity)
    }
}
