package com.iambishistha.omanote.ui.trash

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.trash.TrashKind
import com.iambishistha.omanote.data.trash.TrashPurger
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ConfirmDialog
import com.iambishistha.omanote.ui.components.DialogAction
import com.iambishistha.omanote.ui.components.DrawerItem
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.MenuDrawer
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.BottomNavClearance
import com.iambishistha.omanote.ui.shell.HeadingActions
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.SurfaceRadius
import kotlinx.coroutines.launch

private sealed interface Confirm {
    data class Erase(val entry: TrashEntry) : Confirm
    data object Empty : Confirm
}

/** "Note · deleted 5 days ago · 25 days left" (with "Folder with 4 todos" for what comes back with it). */
internal fun trashLine(e: TrashEntry, now: Long, zone: java.time.ZoneId): String {
    val kind = when (e.kind) {
        TrashKind.TODO -> "Todo"
        TrashKind.NOTE -> "Note"
        TrashKind.BOOKMARK -> "Link"
        TrashKind.EVENT -> "Event"
        TrashKind.PAGE -> "Page"
        TrashKind.FILE -> "File"
        TrashKind.TODO_FOLDER, TrashKind.NOTE_FOLDER -> "Folder"
        TrashKind.BOOKMARK_CATEGORY -> "Category"
    }
    val noun = when (e.kind) {
        TrashKind.TODO_FOLDER -> "todo"
        TrashKind.NOTE_FOLDER -> "note"
        TrashKind.BOOKMARK_CATEGORY -> "link"
        TrashKind.PAGE -> "item"
        else -> null
    }
    val with = if (noun != null && e.withCount > 0) " with ${e.withCount} ${if (e.withCount == 1) noun else noun + "s"}" else ""
    // Calendar days, so something deleted at 23:50 reads "yesterday" ten minutes later.
    val day = { ms: Long -> java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate() }
    val days = java.time.temporal.ChronoUnit.DAYS.between(day(e.deletedAt), day(now)).toInt().coerceAtLeast(0)
    val ago = when (days) { 0 -> "today"; 1 -> "yesterday"; else -> "$days days ago" }
    val left = TrashPurger.TRASH_DAYS - days
    val leftText = if (left <= 0) "goes today" else "$left ${if (left == 1) "day" else "days"} left"
    return "$kind$with · deleted $ago · $leftText"
}

/**
 * Trash (spec 2026-11-19-android-trash): what was deleted in the last 30 days, newest first. Tap a
 * row for Restore or Delete forever; Empty trash clears it all. Both erasures ask first.
 */
@Composable
fun TrashScreen(model: TrashModel, toasts: ToastQueue) {
    val entries by model.entries.collectAsState()
    val list = entries ?: return
    val c = Omanote.colors
    // The model's app-lived scope: leaving Trash mid-restore doesn't stop it half-way.
    val scope = model.scope
    val clock = LocalClock.current
    val now = clock.now()
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { model.purgeExpired() } }
    fun run(done: String?, title: String, action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
                done?.let { toasts.show(it, title) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("omanote", "Trash action failed", e)
                toasts.show("Couldn't do that", "Try again.")
            }
        }
    }
    var picked by remember { mutableStateOf<TrashEntry?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    val emptyButton: @Composable () -> Unit = {
        if (list.isNotEmpty()) {
            Box(
                Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button) { confirm = Confirm.Empty }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Empty trash", color = c.dangerInk, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
    // On the section's heading row when there is one (as the folder screens' controls are).
    val inHeading = HeadingActions(emptyButton)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = BottomNavClearance + 72.dp)) {
        if (!inHeading) item { Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); emptyButton() } }
        item { Text("Deleted things stay here for 30 days, then go for good.", Modifier.padding(bottom = 16.dp), color = c.inkFaint, fontSize = 13.sp) }
        if (list.isEmpty()) {
            item {
                Text(
                    "Nothing in Trash.\nDeleted things stay here for 30 days.",
                    Modifier.fillMaxWidth().padding(vertical = 64.dp),
                    color = c.inkFaint, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 22.sp,
                )
            }
        } else {
            // One bordered card, like Settings', drawn a row at a time: the line behind each row shows
            // as its edges and as the rule under it.
            itemsIndexed(list, key = { _, e -> e.kind.name + e.id }) { i, e ->
                val top = if (i == 0) SurfaceRadius else 0.dp
                val bottom = if (i == list.lastIndex) SurfaceRadius else 0.dp
                fun round(by: androidx.compose.ui.unit.Dp) = RoundedCornerShape((top - by).coerceAtLeast(0.dp), (top - by).coerceAtLeast(0.dp), (bottom - by).coerceAtLeast(0.dp), (bottom - by).coerceAtLeast(0.dp))
                Box(Modifier.fillMaxWidth().clip(round(0.dp)).background(c.canvas).background(c.line).padding(start = 1.dp, end = 1.dp, top = if (i == 0) 1.dp else 0.dp, bottom = 1.dp)) {
                    Box(Modifier.clip(round(1.dp)).background(c.canvas).background(c.surface)) { TrashRow(e, now, clock.zone) { picked = e } }
                }
            }
        }
    }

    picked?.let { e ->
        MenuDrawer(
            e.title,
            listOf(
                DrawerItem("Restore", Phosphor.ArrowCounterClockwise) {
                    picked = null
                    run("Restored", e.title) { model.restore(e) }
                },
                DrawerItem("Delete forever", Phosphor.Trash, destructive = true) { picked = null; confirm = Confirm.Erase(e) },
            ),
            onDismiss = { picked = null },
        )
    }

    confirm?.let { which ->
        val (title, message) = when (which) {
            is Confirm.Erase -> "Delete “${which.entry.title}” for good?" to "This can't be undone."
            Confirm.Empty -> list.sumOf { 1 + it.withCount }.let { n -> "Empty trash?" to "$n ${if (n == 1) "thing goes" else "things go"} for good. This can't be undone." }
        }
        ConfirmDialog(
            title = title,
            message = message,
            actions = listOf(
                DialogAction("Cancel", ButtonVariant.Soft) { confirm = null },
                DialogAction("Delete", ButtonVariant.Danger) {
                    confirm = null
                    run(null, "") { if (which is Confirm.Erase) model.erase(which.entry) else model.empty() }
                },
            ),
            onDismiss = { confirm = null },
        )
    }
}

@Composable
private fun TrashRow(e: TrashEntry, now: Long, zone: java.time.ZoneId, onClick: () -> Unit) {
    val c = Omanote.colors
    val icon = when (e.kind) {
        TrashKind.TODO -> Phosphor.CheckSquare
        TrashKind.NOTE -> Phosphor.FileText
        TrashKind.BOOKMARK -> Phosphor.BookmarkSimple
        TrashKind.EVENT -> Phosphor.ClockAfternoon
        TrashKind.PAGE -> Phosphor.Scroll
        TrashKind.FILE -> Phosphor.FileText
        TrashKind.TODO_FOLDER, TrashKind.NOTE_FOLDER, TrashKind.BOOKMARK_CATEGORY -> Phosphor.Folder
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClickLabel = "Restore or delete", role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(14.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(e.title, color = c.ink, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(trashLine(e, now, zone), color = c.inkFaint, fontSize = 12.sp)
        }
    }
}
