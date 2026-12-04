package com.iambishistha.omanote.editor.ui

import androidx.compose.foundation.text.BasicTextField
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

private val HIGHLIGHT = Color(0x33FFC857)

/** Callbacks a [BlockField] raises, all in sentinel-free offsets. */
class FieldEvents(
    val onEdit: (raw: String, selection: TextRange) -> Unit,
    val onSelection: (selection: TextRange) -> Unit,
    val onEnter: (rawWithoutNewline: String, at: Int) -> Unit,
    val onMergeBackward: () -> Unit,
    val onTab: (shift: Boolean) -> Unit,
    val onFocus: (focused: Boolean) -> Unit,
)

/** One block's editable text. [rich] carries marks for text blocks; code blocks pass plain text and `isCode`. */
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
) {
    val raw = rich.text
    val full = SENTINEL + raw
    var selection by remember(blockId) { mutableStateOf(TextRange(full.length)) }
    var composition by remember(blockId) { mutableStateOf<TextRange?>(null) }
    // Apply a caret move from the editor in the same composition that shows the new text. Doing
    // it later (in an effect) left one frame where a key typed after a merge used the old caret.
    val caretSeen = remember(blockId) { arrayOfNulls<Int>(1) }
    if (caretOffset != caretSeen[0]) {
        caretSeen[0] = caretOffset
        if (caretOffset != null) {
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
    androidx.compose.foundation.layout.Box(modifier) {
    BasicTextField(
        value = value,
        onValueChange = { new ->
            if (!new.text.startsWith(SENTINEL)) {
                composition = null
                events.onMergeBackward()
                return@BasicTextField
            }
            val newRaw = new.text.substring(1)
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
            events.onEdit(newRaw, rawSel)
        },
        textStyle = textStyle,
        cursorBrush = SolidColor(textStyle.color.takeIf { it != Color.Unspecified } ?: Color.Black),
        visualTransformation = com.iambishistha.omanote.ui.theme.Omanote.colors.let { c -> remember(rich, c.infoInk, c.surfaceMuted) { MarksTransformation(rich, link = c.infoInk, codeBg = c.surfaceMuted) } },
        modifier = Modifier.fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused; events.onFocus(it.isFocused) }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val collapsed = value.selection.collapsed
                when {
                    e.key == Key.Backspace && collapsed && value.selection.start <= 1 -> {
                        events.onMergeBackward(); true
                    }
                    e.key == Key.Enter && e.isShiftPressed && !isCode -> {
                        // Hard break, as Shift+Enter does on the web.
                        val at = value.selection.min - 1
                        val newRaw = raw.substring(0, at) + "\n" + raw.substring(value.selection.max - 1)
                        selection = TextRange(at + 2)
                        events.onEdit(newRaw, TextRange(at + 1)); true
                    }
                    e.key == Key.Tab -> {
                        events.onTab(e.isShiftPressed); true
                    }
                    else -> false
                }
            }
            .testTag("field-$blockId"),
    )
    // The `#` and `:` pickers (useTiptapHashtagPicker / useTiptapEmojiPicker), on the text without the sentinel.
    if (focused && !isCode) {
        val rawValue = TextFieldValue(raw, TextRange(value.selection.start - 1, value.selection.end - 1))
        com.iambishistha.omanote.ui.components.TextSuggestions(rawValue) { picked ->
            selection = TextRange(picked.selection.start + 1)
            composition = null
            events.onEdit(picked.text, picked.selection)
        }
    }
    }
}

/** Draws marks and hashtags over the sentinel-prefixed text without changing offsets. */
/** [link] and [codeBg] come from the theme, so they read in dark mode and over a scene. */
private class MarksTransformation(private val rich: RichText, private val link: Color, private val codeBg: Color) : VisualTransformation {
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
            rich.hashtagRanges().forEach { r -> style(SpanStyle(background = HIGHLIGHT), r.first, r.last + 1) }
        }.toAnnotatedString()
        return TransformedText(styled, OffsetMapping.Identity)
    }
}
