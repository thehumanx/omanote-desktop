package com.iambishistha.omanote.ui.composer

import com.iambishistha.omanote.platform.typing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.components.FolderGlyph
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.theme.fade

/**
 * A folder the composer can save into: [value] is what the composer's folder text becomes
 * (empty for "no folder"), [label] what the tab and the stack show.
 */
data class FolderChoice(val value: String, val label: String, val icon: String? = null, val color: String? = null, val pinned: Boolean = false, val count: Int? = null)

/**
 * The composer's folder tab, sitting on its card like a folder's: tap it to pick another folder
 * (unless [fixed]). [tuck]: how much more of it there is behind the card.
 */
@Composable
fun ComposerFolderTab(choice: FolderChoice, picking: Boolean, fixed: Boolean, tuck: androidx.compose.ui.unit.Dp = 0.dp, onClick: () -> Unit) {
    val base = LocalBaseColors.current
    val style = folderColorStyle(base, choice.color)
    Row(
        Modifier
            .clip(RoundedCornerShape(topStart = COMPOSER_RADIUS, topEnd = COMPOSER_RADIUS))
            // The same tab colour as a folder card's.
            .background(com.iambishistha.omanote.ui.folders.folderTabColor(base, choice.color))
            .then(
                if (fixed) Modifier
                else Modifier.clickable(onClickLabel = if (picking) "Keep this folder" else "Change folder", onClick = onClick),
            )
            .semantics { contentDescription = if (fixed) choice.label else "Folder: ${choice.label}" }
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .padding(bottom = tuck),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val ink = style?.ink ?: base.inkMuted
        if (fixed) Icon(Phosphor.Clock, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
        else FolderGlyph(choice.icon, choice.color, size = 16.dp, open = true)
        Text(choice.label, Modifier.weight(1f, fill = false), color = ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // No count here: while writing it's noise. The folder list below shows a todo folder's open count.
    }
}

/** The card's border colour for [choice]: its folder's colour, or the plain line. */
@Composable
fun folderCardBorder(choice: FolderChoice?): Color {
    val base = LocalBaseColors.current
    return folderColorStyle(base, choice?.color)?.surface ?: base.line
}

/**
 * Picking a folder: the folders as a stack of dividers in their colours, the current one first and
 * outlined, then pinned, recently used, and the rest, with "New folder" last. With many folders
 * (or once "New folder" is tapped) a field on top searches them; a name no folder has offers to
 * create it.
 */
@Composable
fun FolderStack(choices: List<FolderChoice>, current: FolderChoice, recent: List<String>, allowCreate: Boolean = true, onPick: (String) -> Unit) {
    val c = Omanote.colors
    var query by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val showField = naming || choices.size > SEARCH_FROM
    LaunchedEffect(naming) { if (naming) runCatching { field.requestFocus() } }
    Column(
        Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showField) {
            BasicTextField(
                value = query,
                onValueChange = { query = it.replace("\n", "") },
                singleLine = true,
                textStyle = TextStyle(color = c.ink, fontSize = 15.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
                cursorBrush = SolidColor(c.ink),
                modifier = Modifier.typing()
                    .fillMaxWidth()
                    .focusRequester(field)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .semantics { contentDescription = "Search or name a folder" },
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) Text(if (naming) "New folder name" else "Search or create a folder", color = c.placeholder, fontSize = 15.sp)
                        inner()
                    }
                },
            )
        }
        val q = query.trim()
        if (q.isNotEmpty()) {
            val hits = choices.filter { it.label.contains(q, ignoreCase = true) }
            for (choice in hits) Divider(choice, choice.value.equals(current.value, ignoreCase = true)) { onPick(choice.value) }
            if (allowCreate && choices.none { it.label.equals(q, ignoreCase = true) || it.value.equals(q, ignoreCase = true) }) CreateRow("Create “$q”") { onPick(q) }
        } else {
            Divider(current, true) { onPick(current.value) }
            val others = choices.filter { !it.value.equals(current.value, ignoreCase = true) }
            val pinned = others.filter { it.pinned }
            val recentChoices = recent.mapNotNull { r -> others.firstOrNull { it.value.equals(r, ignoreCase = true) } }.filter { !it.pinned }
            val rest = others.filter { !it.pinned && it !in recentChoices }
            Group("Pinned", pinned, onPick)
            Group("Recent", recentChoices, onPick)
            Group("All", rest, onPick)
            if (allowCreate && !naming) CreateRow("New folder") { naming = true }
        }
    }
}

@Composable
private fun Group(label: String, choices: List<FolderChoice>, onPick: (String) -> Unit) {
    if (choices.isEmpty()) return
    Text(label.uppercase(), Modifier.padding(start = 4.dp, top = 8.dp), color = Omanote.colors.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
    for (choice in choices) Divider(choice, false) { onPick(choice.value) }
}

/** One folder in the stack: a divider in its colour, with its icon, name and (todo folders) open count. */
@Composable
private fun Divider(choice: FolderChoice, current: Boolean, onClick: () -> Unit) {
    val base = LocalBaseColors.current
    val style = folderColorStyle(base, choice.color)
    val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(style?.surface ?: base.surfaceMuted)
            .then(if (current) Modifier.border(2.dp, base.ink, shape) else Modifier)
            .clickable(onClick = onClick)
            .semantics { role = Role.Button; selected = current }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val ink = style?.ink ?: base.inkMuted
        FolderGlyph(choice.icon, choice.color, size = 16.dp)
        Text(choice.label, Modifier.weight(1f), color = ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        choice.count?.let { Text("$it", color = ink, fontSize = 12.sp) }
    }
}

@Composable
private fun CreateRow(text: String, onClick: () -> Unit) {
    val c = Omanote.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, c.lineStrong, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Phosphor.FolderPlus, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(16.dp))
        Text(text, color = c.inkMuted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** With more folders than this, the stack opens with its search field. */
private const val SEARCH_FROM = 8

/** The composer card's corners (and its folder tab's top corners). */
internal val COMPOSER_RADIUS = com.iambishistha.omanote.ui.theme.SurfaceRadius
