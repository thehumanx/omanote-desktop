package com.iambishistha.omanote.ui.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.components.folderColorStyle

/**
 * What the right panel holds besides a page: a folder or a tag, with a page's header (its icon at
 * the start, its actions and ✕ at the end) and title, then its [content] filling the rest.
 * The panel's card (its colour and corners) is the shell's, as for a page.
 */
@Composable
fun FolderPanel(
    name: String,
    icon: String?,
    color: String?,
    menu: List<FolderMenuEntry>,
    onClose: () -> Unit,
    closeLabel: String = "Close folder",
    glyph: (@Composable () -> Unit)? = null,
    /** Beside the title: a todo folder's progress. */
    badge: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    val c = Omanote.colors
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = com.iambishistha.omanote.ui.pages.HEADER_ACTION_END, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val style = folderColorStyle(c, color)
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(style?.surface ?: c.surfaceMuted), contentAlignment = Alignment.Center) {
                glyph?.invoke() ?: com.iambishistha.omanote.ui.components.FolderGlyph(icon, color, size = 20.dp, open = true)
            }
            Box(Modifier.weight(1f))
            for (entry in menu) {
                com.iambishistha.omanote.ui.pages.HeaderAction(entry.icon, entry.label, tint = c.inkMuted, activeTint = if (entry.destructive) c.dangerInk else null, onClick = entry.onClick)
            }
            com.iambishistha.omanote.ui.pages.HeaderAction(Phosphor.X, closeLabel, tint = c.inkMuted, onClick = onClose)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                color = c.ink,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(Modifier.padding(start = 10.dp)) { badge() }
        }
        // The list scrolls under the header; its own padding keeps it level with the title.
        androidx.compose.runtime.CompositionLocalProvider(LocalLiftedListEnd provides 24.dp) {
            content(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** What the right panel shows besides a page, encoded in [com.iambishistha.omanote.ui.shell.Navigator.page]. */
sealed interface PanelItem {
    data class Folder(val target: com.iambishistha.omanote.domain.FolderTarget) : PanelItem
    data class Tag(val tag: String) : PanelItem

    companion object {
        private const val FOLDER = "folder:"
        private const val TAG = "tag:"

        fun id(item: PanelItem): String = when (item) {
            is Folder -> FOLDER + item.target.kind + ":" + item.target.folderKey
            is Tag -> TAG + item.tag
        }

        /** The item a panel id names; null for a page's id. */
        fun of(id: String): PanelItem? = when {
            id.startsWith(FOLDER) -> id.removePrefix(FOLDER).split(":", limit = 2).takeIf { it.size == 2 }?.let { (kind, key) -> Folder(com.iambishistha.omanote.domain.FolderTarget(kind, key)) }
            id.startsWith(TAG) -> Tag(id.removePrefix(TAG))
            else -> null
        }
    }
}
