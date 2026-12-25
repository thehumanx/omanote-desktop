package com.iambishistha.omanote.ui.folders

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.components.FolderIconView
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How a module's folders are shown with none open: rows (the web's default) or gallery cards. */
enum class FolderViewMode(val stored: String) { List("list"), Gallery("gallery") }

/** The web's localStorage keys for each module's view mode (usePersistedFolderViewMode). */
object FolderViewKeys {
    const val TODOS = "omanote.todo-folder-view-mode"
    const val NOTES = "omanote.notes-folder-view-mode"
    const val BOOKMARKS = "omanote.bookmarks-category-view-mode"
}

/** Each module's list / gallery choice, kept on the device. A value it doesn't know reads as list. */
class FolderViewModes(private val prefs: SharedPreferences) {
    private val flows = HashMap<String, MutableStateFlow<FolderViewMode>>()

    fun mode(key: String): StateFlow<FolderViewMode> = flows.getOrPut(key) {
        MutableStateFlow(FolderViewMode.entries.firstOrNull { it.stored == prefs.getString(key, null) } ?: FolderViewMode.List)
    }

    fun set(key: String, mode: FolderViewMode) {
        prefs.edit().putString(key, mode.stored).apply()
        (mode(key) as MutableStateFlow).value = mode
    }
}

val LocalFolderViewModes = staticCompositionLocalOf<FolderViewModes?> { null }

/**
 * One folder in the list view (FolderNavRow, TodoFolderRow): the icon on its colour's tint, the
 * name, then [badge]: a todo folder's open count; notes and bookmark folders have none (a tally of
 * what's kept asks nothing of you). On a phone the whole row opens the folder; its actions live
 * inside it.
 */
@Composable
fun FolderListRow(name: String, icon: String?, color: String?, onOpen: () -> Unit, badge: @Composable () -> Unit = {}) {
    val c = Omanote.colors
    // Lifted as the open folder, the same row folds it again.
    val slot = LocalOpenFolder.current
    val open = slot?.open == true
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClickLabel = if (open) "Fold $name" else "Open $name") { if (open) slot?.close?.invoke() else onOpen() }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FolderIconView(icon, color, size = 32.dp, open = open)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, Modifier.weight(1f, fill = false), color = c.inkMuted, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            badge()
        }
    }
}

/** A folder row's count pill. */
@Composable
fun CountPill(text: String) {
    val c = Omanote.colors
    Text(text, Modifier.clip(CircleShape).background(c.surfaceMuted).padding(horizontal = 8.dp, vertical = 2.dp), color = c.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

/** A todo folder's badge, in the list and on its gallery card: nothing for an empty folder, ✅ once
 *  everything is done, else how many are still open. Not done/total: "0/200" first reads as a verdict. */
@Composable
fun TodoProgressBadge(done: Int, total: Int) {
    when {
        total == 0 -> Unit
        done == total -> Text("✅", Modifier.semantics { contentDescription = "$total completed" }, fontSize = 14.sp)
        else -> CountPill("${total - done}")
    }
}

/** FolderNavSectionLabel: "PINNED" in small caps with a rule running to the edge. */
@Composable
fun FolderSectionLabel(text: String) {
    val c = Omanote.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text.uppercase(), color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        Box(Modifier.weight(1f).height(1.dp).background(c.line))
    }
}

/** The rule between the pinned group and the rest (`my-3`): a line, so it never reads as list spacing. */
@Composable
fun FolderGroupRule() {
    Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(1.dp).background(Omanote.colors.line))
}
