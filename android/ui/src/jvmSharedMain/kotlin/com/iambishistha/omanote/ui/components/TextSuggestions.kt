package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import com.iambishistha.omanote.domain.ActiveToken
import com.iambishistha.omanote.domain.EmojiMatch
import com.iambishistha.omanote.domain.HashtagUsage
import com.iambishistha.omanote.domain.findActiveEmojiTrigger
import com.iambishistha.omanote.domain.findActiveHashtag
import com.iambishistha.omanote.domain.hashtagColor
import com.iambishistha.omanote.domain.hashtagSuggestions
import com.iambishistha.omanote.domain.replaceToken
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every hashtag use, newest data first, for the `#` pickers. Provided once at the app's root. */
val LocalHashtagUsages = compositionLocalOf<List<HashtagUsage>> { emptyList() }

/** QUICK_PICK_EMOJIS (src/lib/bookmark-category-icon.ts): what `:` alone suggests. */
val QUICK_PICK_EMOJIS = listOf("📁", "⭐", "🔥", "🚀", "💡", "📚", "💻", "🎨", "🎵", "🎮", "💰", "🌍", "🧠", "🏆", "✨", "⚙️")

/** Draws a plain field's hashtags in their colours, as the web's composer highlights them. Offsets are unchanged. */
@Composable
fun rememberHashtagHighlight(): VisualTransformation {
    val dark = Omanote.dark
    return remember(dark) {
        VisualTransformation { text ->
            TransformedText(hashtagHighlight(text.text, dark), OffsetMapping.Identity)
        }
    }
}

private fun hashtagHighlight(text: String, dark: Boolean): AnnotatedString = AnnotatedString.Builder().apply {
    append(text)
    var offset = 0
    for (s in com.iambishistha.omanote.domain.hashtagHighlightSegments(text)) {
        val name = s.name
        if (s.isHashtag && name != null) {
            val color = hashtagColor(name)
            addStyle(
                androidx.compose.ui.text.SpanStyle(
                    color = Color(android.graphics.Color.parseColor(if (dark) color.darkText else color.lightText)),
                    background = Color(if (dark) color.darkBg else color.lightBg),
                ),
                offset,
                offset + s.text.length,
            )
        }
        offset += s.text.length
    }
}.toAnnotatedString()

/**
 * Clear room around the card, inside the popup window: a window clips whatever is drawn outside it,
 * shadows included, so without it the card had no shadow-soft.
 */
private val SHADOW_ROOM = 12.dp

/**
 * Below the field when there's room, otherwise above it; kept on screen sideways (the web's dropdown
 * placement). The popup holds the card plus [insetPx] of shadow room on every side; the placement is
 * the card's, and the window is moved out by the room so the card lands in the same spot.
 */
internal class BelowOrAbove(private val gapPx: Int, private val marginPx: Int, private val insetPx: Int = 0) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val card = IntSize(popupContentSize.width - 2 * insetPx, popupContentSize.height - 2 * insetPx)
        val below = windowSize.height - anchorBounds.bottom - marginPx
        val above = anchorBounds.top - marginPx
        val placeAbove = card.height > below && above > below
        val y = if (placeAbove) maxOf(marginPx, anchorBounds.top - card.height - gapPx) else minOf(windowSize.height - card.height - marginPx, anchorBounds.bottom + gapPx)
        val x = anchorBounds.left.coerceIn(marginPx, maxOf(marginPx, windowSize.width - card.width - marginPx))
        return IntOffset(x - insetPx, y - insetPx)
    }
}

/**
 * HashtagPickerDropdown and EmojiPickerDropdown for one plain text field: while the caret is in a
 * `#tag`, the user's tags; in a `:shortcode`, matching emoji. Picking one swaps the token for it.
 * Place it in the same Box as the field, so the dropdown anchors to the field.
 */
@Composable
fun TextSuggestions(value: TextFieldValue, onChange: (TextFieldValue) -> Unit) {
    if (!value.selection.collapsed) return
    val cursor = value.selection.end
    val hashtag = findActiveHashtag(value.text, cursor)
    val emoji = if (hashtag == null) findActiveEmojiTrigger(value.text, cursor) else null
    if (hashtag == null && emoji == null) return

    fun pick(token: ActiveToken, insert: String) {
        val (text, caret) = replaceToken(value.text, token, insert)
        onChange(TextFieldValue(text, TextRange(caret)))
    }

    val density = LocalDensity.current
    val provider = remember(density) { with(density) { BelowOrAbove(6.dp.roundToPx(), 8.dp.roundToPx(), SHADOW_ROOM.roundToPx()) } }
    if (hashtag != null) {
        val usages = LocalHashtagUsages.current
        val names = remember(hashtag.partial, usages) { hashtagSuggestions(hashtag.partial, usages) }
        OPopup(provider) {
            val c = com.iambishistha.omanote.ui.theme.Omanote.colors // the overlay surfaces OPopup/ODialog provide, not the scene ones outside
            Dropdown {
                if (names.isEmpty()) Empty("Type to create a new hashtag")
                for (name in names) Item("#$name", { pick(hashtag, "#$name") }) { HashtagChip(name) }
            }
        }
    } else if (emoji != null) {
        val assets = com.iambishistha.omanote.platform.rememberAssets()
        val matches by produceState<List<EmojiMatch>?>(null, emoji.partial) {
            val found = withContext(Dispatchers.Default) {
                val index = EmojiIndexCache.get(assets)
                if (emoji.partial.isEmpty()) QUICK_PICK_EMOJIS.map { EmojiMatch(it, index.nameOf(it).orEmpty()) } else index.search(emoji.partial)
            }
            // State is written on the main thread: a test's effect dispatcher resumes wherever the work finished.
            withContext(Dispatchers.Main.immediate) { this@produceState.value = found }
        }
        val list = matches ?: return
        OPopup(provider) {
            val c = com.iambishistha.omanote.ui.theme.Omanote.colors // the overlay surfaces OPopup/ODialog provide, not the scene ones outside
            Dropdown(scroll = true) {
                if (list.isEmpty()) Empty("No matching emoji")
                for (m in list) {
                    Item("Use ${m.name.ifEmpty { m.emoji }}", { pick(emoji, m.emoji) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(m.emoji, fontSize = 18.sp)
                            Text(m.name.ifEmpty { m.emoji }.replaceFirstChar { it.uppercase() }, color = Omanote.colors.inkFaint, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** OPopup with a custom placement; never takes focus, so typing carries on in the field. */
@Composable
private fun OPopup(provider: PopupPositionProvider, content: @Composable () -> Unit) =
    androidx.compose.ui.window.Popup(popupPositionProvider = provider) { com.iambishistha.omanote.ui.theme.OverlayColors(content = content) }

@Composable
private fun Dropdown(scroll: Boolean = false, content: @Composable () -> Unit) {
    val c = Omanote.colors
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    Column(
        Modifier
            .padding(SHADOW_ROOM)
            .width(208.dp)
            // shadow-soft (0 4px 16px, 8% black).
            .shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.16f))
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape)
            .then(if (scroll) Modifier.heightIn(max = 256.dp).verticalScroll(rememberScrollState()) else Modifier)
            .padding(4.dp),
    ) { content() }
}

@Composable
private fun Item(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = label }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun Empty(text: String) = Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = Omanote.colors.inkFaint, fontSize = 12.sp)

/** HashtagChip: the tag in its own colours. */
@Composable
fun HashtagChip(name: String) {
    val dark = Omanote.dark
    val color = hashtagColor(name)
    Text(
        "#$name",
        Modifier.clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.Radius.appBadge)).background(Color(if (dark) color.darkBg else color.lightBg)).padding(horizontal = 8.dp, vertical = 2.dp),
        color = Color(android.graphics.Color.parseColor(if (dark) color.darkText else color.lightText)),
        fontSize = 12.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.Medium,
    )
}
