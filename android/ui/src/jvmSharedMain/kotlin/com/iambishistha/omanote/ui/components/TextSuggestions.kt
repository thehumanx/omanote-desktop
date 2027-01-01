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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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

/** Draws a plain field's hashtags in their colours, as a saved note shows them; give the field [tagBackgrounds] for their rounded wash. Offsets are unchanged. */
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
        if (s.isHashtag && name != null) styleHashtag(name, offset, offset + s.text.length, dark)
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
 * The keys a suggestion list takes before its field does, since the list never has focus: ↑ and ↓
 * move the highlight, Enter or Tab picks it, Esc closes the list. Put [suggestionKeys] outermost on
 * the field's modifier (before its own key handling) and hand the same object to [TextSuggestions].
 */
class SuggestionKeys {
    internal var handler: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null
}

@Composable
fun rememberSuggestionKeys(): SuggestionKeys = remember { SuggestionKeys() }

fun Modifier.suggestionKeys(keys: SuggestionKeys): Modifier = onPreviewKeyEvent { e -> keys.handler?.invoke(e) == true }

/** What the list's keys do with [count] rows: null when it doesn't take the key. */
internal fun suggestionKey(key: androidx.compose.ui.input.key.Key, highlighted: Int, count: Int): SuggestionMove? = when {
    count == 0 -> if (key == androidx.compose.ui.input.key.Key.Escape) SuggestionMove.Close else null
    key == androidx.compose.ui.input.key.Key.DirectionDown -> SuggestionMove.To((highlighted + 1) % count)
    key == androidx.compose.ui.input.key.Key.DirectionUp -> SuggestionMove.To((highlighted - 1 + count) % count)
    key == androidx.compose.ui.input.key.Key.Enter || key == androidx.compose.ui.input.key.Key.NumPadEnter || key == androidx.compose.ui.input.key.Key.Tab -> SuggestionMove.Pick
    key == androidx.compose.ui.input.key.Key.Escape -> SuggestionMove.Close
    else -> null
}

internal sealed interface SuggestionMove {
    data class To(val index: Int) : SuggestionMove
    data object Pick : SuggestionMove
    data object Close : SuggestionMove
}

/**
 * The `#` list's rows: the tags that start with what's typed, and "Add #what's typed" unless that
 * tag exists. Add comes first when no tag matches, else second: the closest tag stays one Enter
 * away, and a new one never sits at the bottom of eight.
 */
internal fun hashtagRows(partial: String, names: List<String>): List<HashtagRow> {
    val rows = names.map { HashtagRow(it, adds = false) }.toMutableList()
    if (partial.isNotEmpty() && names.none { it.equals(partial, ignoreCase = true) }) {
        rows.add(if (rows.isEmpty()) 0 else 1, HashtagRow(partial, adds = true))
    }
    return rows
}

internal data class HashtagRow(val name: String, val adds: Boolean)

/**
 * HashtagPickerDropdown and EmojiPickerDropdown for one plain text field: while the caret is in a
 * `#tag`, the user's tags; in a `:shortcode`, matching emoji. Picking one swaps the token for it.
 * Place it in the same Box as the field, so the dropdown anchors to the field. With [keys] (the
 * field's [suggestionKeys]), the arrows, Enter, Tab and Esc work the list.
 */
@Composable
fun TextSuggestions(value: TextFieldValue, keys: SuggestionKeys? = null, onChange: (TextFieldValue) -> Unit) {
    val cursor = value.selection.end
    val hashtag = if (value.selection.collapsed) findActiveHashtag(value.text, cursor) else null
    val emoji = if (value.selection.collapsed && hashtag == null) findActiveEmojiTrigger(value.text, cursor) else null
    // Esc closes the list until the caret leaves this token.
    val token = hashtag?.let { "#${it.start}" } ?: emoji?.let { ":${it.start}" }
    var closed by remember { mutableStateOf<String?>(null) }
    if (token == null || token != closed) closed = null
    if (keys != null) androidx.compose.runtime.DisposableEffect(keys) { onDispose { keys.handler = null } }
    if (token == null || closed == token) { keys?.handler = null; return }
    // Escape (the window's back) closes the list, not the sheet the field sits in.
    androidx.activity.compose.BackHandler { closed = token; keys?.handler = null }

    fun pick(token: ActiveToken, insert: String) {
        val (text, caret) = replaceToken(value.text, token, insert)
        onChange(TextFieldValue(text, TextRange(caret)))
    }

    val density = LocalDensity.current
    val provider = remember(density) { with(density) { BelowOrAbove(6.dp.roundToPx(), 8.dp.roundToPx(), SHADOW_ROOM.roundToPx()) } }
    // The highlighted row, back to the first whenever what's typed changes.
    var highlighted by remember(hashtag?.partial, emoji?.partial) { mutableIntStateOf(0) }
    fun listen(count: Int, pickAt: (Int) -> Unit) {
        keys?.handler = handler@{ e ->
            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@handler false
            when (val move = suggestionKey(e.key, highlighted.coerceIn(0, maxOf(0, count - 1)), count)) {
                is SuggestionMove.To -> { highlighted = move.index; true }
                SuggestionMove.Pick -> { pickAt(highlighted.coerceIn(0, count - 1)); true }
                SuggestionMove.Close -> { closed = token; keys?.handler = null; true }
                null -> false
            }
        }
    }
    if (hashtag != null) {
        val usages = LocalHashtagUsages.current
        val rows = remember(hashtag.partial, usages) { hashtagRows(hashtag.partial, hashtagSuggestions(hashtag.partial, usages)) }
        listen(rows.size) { pick(hashtag, "#${rows[it].name}") }
        OPopup(provider) {
            val c = com.iambishistha.omanote.ui.theme.Omanote.colors // the overlay surfaces OPopup/ODialog provide, not the scene ones outside
            Dropdown {
                if (rows.isEmpty()) Empty("Type to create a new hashtag")
                rows.forEachIndexed { i, row ->
                    if (row.adds) Item("Add #${row.name}", { pick(hashtag, "#${row.name}") }, i == highlighted) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Add", color = Omanote.colors.inkMuted, fontSize = 13.sp)
                            HashtagChip(row.name)
                        }
                    } else Item("#${row.name}", { pick(hashtag, "#${row.name}") }, i == highlighted) { HashtagChip(row.name) }
                }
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
        val list = matches ?: run { keys?.handler = null; return }
        listen(list.size) { pick(emoji, list[it].emoji) }
        OPopup(provider) {
            val c = com.iambishistha.omanote.ui.theme.Omanote.colors // the overlay surfaces OPopup/ODialog provide, not the scene ones outside
            Dropdown(scroll = true) {
                if (list.isEmpty()) Empty("No matching emoji")
                list.forEachIndexed { i, m ->
                    Item("Use ${m.name.ifEmpty { m.emoji }}", { pick(emoji, m.emoji) }, i == highlighted) {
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

/** One row of a [KeyedMenu]. */
class MenuRow(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val tag: String = "")

/**
 * A short list under a field, driven from the keyboard as the `#` list is: arrows move, Enter or
 * Tab picks, Escape closes it until [token] changes. Null [token]: nothing shows. Place it right
 * after the field it belongs to; [keys] go on an ancestor of that field.
 */
@Composable
fun KeyedMenu(token: String?, rows: List<MenuRow>, keys: SuggestionKeys, tag: String = "keyed-menu", onPick: (Int) -> Unit) {
    var closed by remember { mutableStateOf<String?>(null) }
    if (token == null || token != closed) closed = null
    androidx.compose.runtime.DisposableEffect(keys) { onDispose { keys.handler = null } }
    if (token == null || closed == token || rows.isEmpty()) { keys.handler = null; return }
    androidx.activity.compose.BackHandler { closed = token; keys.handler = null }
    var highlighted by remember(token) { mutableIntStateOf(0) }
    val count = rows.size
    keys.handler = handler@{ e ->
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@handler false
        when (val move = suggestionKey(e.key, highlighted.coerceIn(0, count - 1), count)) {
            is SuggestionMove.To -> { highlighted = move.index; true }
            SuggestionMove.Pick -> { onPick(highlighted.coerceIn(0, count - 1)); true }
            SuggestionMove.Close -> { closed = token; keys.handler = null; true }
            null -> false
        }
    }
    val density = LocalDensity.current
    val provider = remember(density) { with(density) { BelowOrAbove(6.dp.roundToPx(), 8.dp.roundToPx(), SHADOW_ROOM.roundToPx()) } }
    OPopup(provider) {
        Dropdown(scroll = true, tag = tag) {
            rows.forEachIndexed { i, row ->
                Item(row.label, { onPick(i) }, i == highlighted, row.tag) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.icon?.let { androidx.compose.material3.Icon(it, null, Modifier.size(16.dp), tint = Omanote.colors.inkMuted) }
                        Text(row.label, color = Omanote.colors.ink, fontSize = 14.sp)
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
private fun Dropdown(scroll: Boolean = false, tag: String = "", content: @Composable () -> Unit) {
    val c = Omanote.colors
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    Column(
        Modifier
            .testTag(tag)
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

/** One row; [highlighted] is the one Enter picks, washed as a hovered row is, and scrolled into view. */
@Composable
private fun Item(label: String, onClick: () -> Unit, highlighted: Boolean = false, tag: String = "", content: @Composable () -> Unit) {
    val into = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(highlighted) { if (highlighted) into.bringIntoView() }
    Row(
        Modifier.testTag(tag).fillMaxWidth().bringIntoViewRequester(into).clip(RoundedCornerShape(12.dp))
            .then(if (highlighted) Modifier.background(Omanote.colors.ink.copy(alpha = 0.08f)) else Modifier)
            .clickable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = label; selected = highlighted }.padding(horizontal = 12.dp, vertical = 8.dp),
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
