package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.layout.width
import com.iambishistha.omanote.platform.typing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.FOLDER_COLORS
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A stored icon worth drawing: one of the named line icons or an emoji; anything else (a stray word) is no icon. */
fun usableIcon(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() && (it in FOLDER_ICONS || isEmojiIcon(it)) }

/** An icon value drawn at [size]: a named line icon in [ink], an emoji, or [fallback] when there's none. */
@Composable
fun IconValue(value: String?, fallback: ImageVector, size: Dp, ink: androidx.compose.ui.graphics.Color) {
    val icon = usableIcon(value)
    val named = icon?.let { FOLDER_ICONS[it] }
    when {
        named != null -> Icon(named, contentDescription = null, tint = ink, modifier = Modifier.size(size))
        icon != null -> Text(icon, fontSize = (size.value * 0.95f).sp, lineHeight = (size.value * 1.1f).sp)
        else -> Icon(fallback, contentDescription = null, tint = ink, modifier = Modifier.size(size))
    }
}

/** Emoji picked lately (this run), newest first: the picker's "Recent". */
private val recentEmoji = mutableStateListOf<String>()

/** The picker's emoji groups when nothing is searched. */
private val EMOJI_GROUPS = listOf(
    "Work & study" to "💼 📚 📖 📝 ✏️ 🖊️ 🖋️ ✒️ 📌 📎 🗂️ 📁 📅 💡 🧠 🎯 📊 💻 ⚙️ 🔧 🧪 📈",
    "Life & home" to "🏠 🛒 🍳 🧺 🪴 🐶 🐱 👶 ❤️ 🎁 💰 🧾 🏥 💊 🧘 🏃 🛏️ 🚗",
    "Fun & travel" to "✈️ 🧳 🗺️ 🏖️ 🎵 🎬 🎮 📷 🎨 ⚽ 🍕 ☕ 🍰 🎉 🌱 🌙 🌸 🏔️",
    "Symbols" to "⭐ 🔥 ✅ ❗ ❓ 🔒 🔖 🏷️ 🚀 ⚡ 🌍 🔗",
).map { (name, list) -> name to list.split(" ") }

/**
 * Picking an icon and a colour for a folder, category or page, kept small: the preview beside the
 * name, the colours in a row, the Icons / Emoji switch beside the emoji search, then a dense grid.
 * Solid, and nothing behind it is blurred. Only a named icon or an emoji is ever saved.
 */
@Composable
fun IconPickerSheet(
    title: String,
    initialIcon: String?,
    initialColor: String?,
    fallback: ImageVector,
    onSave: (icon: String?, color: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var icon by remember { mutableStateOf(usableIcon(initialIcon)) }
    var color by remember { mutableStateOf(initialColor) }
    var tab by remember { mutableStateOf(if (icon in FOLDER_ICONS) "icons" else "emoji") }
    var query by remember { mutableStateOf("") }
    Sheet(
        label = "Change icon",
        maxWidth = 400.dp,
        onDismiss = onDismiss,
        onSave = {
            icon?.let { if (isEmojiIcon(it)) { recentEmoji.remove(it); recentEmoji.add(0, it); while (recentEmoji.size > 12) recentEmoji.removeAt(recentEmoji.lastIndex) } }
            onSave(icon, color)
        },
    ) {
        val c = Omanote.colors
        val style = folderColorStyle(c, color)
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The preview (the icon as it will look, in its colour) beside the name.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(style?.surface ?: c.surfaceMuted).semantics { contentDescription = "Icon preview" }, contentAlignment = Alignment.Center) {
                    IconValue(icon, fallback, 20.dp, style?.ink ?: c.inkMuted)
                }
                Text(title, Modifier.weight(1f), color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (icon != null) Text("Remove", Modifier.clip(RoundedCornerShape(8.dp)).clickable { icon = null }.padding(horizontal = 8.dp, vertical = 6.dp), color = c.inkMuted, fontSize = 13.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorDot(null, color == null) { color = null }
                for (key in FOLDER_COLORS) ColorDot(key, color == key) { color = key }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChromeSegmented(
                    items = listOf(ChromeSegment("icons", "Icons"), ChromeSegment("emoji", "Emoji")),
                    activeKey = tab,
                    onChange = { tab = it },
                    label = "Icon kind",
                    modifier = Modifier.width(140.dp),
                    fill = true,
                    height = 32.dp,
                )
                if (tab == "emoji") {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.replace("\n", "") },
                        singleLine = true,
                        textStyle = TextStyle(color = c.ink, fontSize = 13.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
                        cursorBrush = SolidColor(c.ink),
                        modifier = Modifier.typing()
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.surfaceMuted)
                            .border(1.dp, c.line, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .semantics { contentDescription = "Search emoji" },
                        decorationBox = { inner -> Box { if (query.isEmpty()) Text("Search: pen, cake…", color = c.placeholder, fontSize = 13.sp); inner() } },
                    )
                }
            }
            val assets = com.iambishistha.omanote.platform.rememberAssets()
            LaunchedEffect(Unit) { withContext(Dispatchers.IO) { EmojiIndexCache.get(assets) } }
            val found by produceState(emptyList<String>(), query) {
                val q = query.trim()
                val hits = if (q.isEmpty()) emptyList() else withContext(Dispatchers.Default) { EmojiIndexCache.get(assets).search(q, limit = 48).map { it.emoji } }
                withContext(Dispatchers.Main.immediate) { value = hits }
            }
            LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.fillMaxWidth().height(232.dp), verticalArrangement = Arrangement.spacedBy(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                fun label(text: String) = item(span = { GridItemSpan(maxLineSpan) }, key = "label-$text") {
                    Text(text.uppercase(), Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp), color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
                if (tab == "icons") {
                    items(FOLDER_ICONS.keys.size, key = { "icon-$it" }) { i ->
                        val name = FOLDER_ICONS.keys.elementAt(i)
                        Cell(name == icon, name, color) { icon = name }
                    }
                } else if (query.isNotBlank()) {
                    if (found.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("No emoji for “${query.trim()}”", Modifier.padding(8.dp), color = c.inkFaint, fontSize = 14.sp) }
                    items(found.size, key = { "found-${found[it]}" }) { i -> Cell(found[i] == icon, found[i], color) { icon = found[i] } }
                } else {
                    if (recentEmoji.isNotEmpty()) {
                        label("Recent")
                        items(recentEmoji.size, key = { "recent-${recentEmoji[it]}" }) { i -> Cell(recentEmoji[i] == icon, recentEmoji[i], color) { icon = recentEmoji[i] } }
                    }
                    for ((group, list) in EMOJI_GROUPS) {
                        label(group)
                        items(list.size, key = { "$group-${list[it]}" }) { i -> Cell(list[i] == icon, list[i], color) { icon = list[i] } }
                    }
                }
            }
        }
    }
}

/** One choice in the grid: a named line icon or an emoji. Icons take the chosen colour's ink; the chosen one sits on its colour's fill. */
@Composable
private fun Cell(selected: Boolean, value: String, color: String?, onClick: () -> Unit) {
    val c = Omanote.colors
    val style = folderColorStyle(c, color)
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(if (selected) style?.surface ?: c.surfaceMuted else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { contentDescription = value; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) { IconValue(value, com.iambishistha.omanote.ui.icons.Phosphor.Folder, 20.dp, style?.ink ?: c.inkMuted) }
}

/** A colour swatch; null is "no colour", crossed through. */
@Composable
private fun ColorDot(key: String?, selected: Boolean, onClick: () -> Unit) {
    val c = Omanote.colors
    val style = folderColorStyle(c, key)
    Box(
        Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(style?.surface ?: c.surfaceMuted)
            .border(1.dp, style?.ink?.copy(alpha = 0.4f) ?: c.lineFocus, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = key ?: "No colour"; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        // The chosen colour carries a check in its own ink, not a ring.
        if (selected) Icon(com.iambishistha.omanote.ui.icons.Phosphor.Check, contentDescription = null, tint = style?.ink ?: c.inkMuted, modifier = Modifier.size(13.dp))
        else if (key == null) Box(Modifier.size(width = 2.dp, height = 14.dp).graphicsLayer { rotationZ = 45f }.background(c.dangerInk.copy(alpha = 0.7f)))
    }
}
