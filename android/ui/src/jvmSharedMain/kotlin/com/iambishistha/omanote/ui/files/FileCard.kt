package com.iambishistha.omanote.ui.files

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.FileSend
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.platform.FileThumbnail
import com.iambishistha.omanote.platform.forDevice
import com.iambishistha.omanote.platform.isDesktop
import com.iambishistha.omanote.platform.rememberFilesPicker
import com.iambishistha.omanote.platform.rememberFolderPicker
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ConfirmDialog
import com.iambishistha.omanote.ui.components.DialogAction
import com.iambishistha.omanote.ui.components.DrawerItem
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.HoverTip
import com.iambishistha.omanote.ui.components.MenuDrawer
import com.iambishistha.omanote.ui.components.RowMenuEntry
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.theme.SurfaceRadius

/** What a card's buttons and menu do. Held by the screen, so a picker or question outlives the card scrolling away. */
class FileCardActions(
    val model: FilesModel,
    val remove: (SendView) -> Unit,
    val pickAgain: (SentFile) -> Unit,
    val moveTo: (SentFile) -> Unit,
    val askToDelete: (SentFile, otherDevice: String) -> Unit,
) {
    fun run(action: FileAction, view: SendView, file: SentFile) {
        when (action) {
            FileAction.OPEN -> model.open(file)
            FileAction.SHOW_IN_FOLDER -> model.showInFolder(view.files.firstOrNull { it.status == FileStatus.Delivered }?.file ?: file)
            FileAction.PICK_AGAIN -> pickAgain(file)
            FileAction.TRY_AGAIN -> model.tryAgain(file)
        }
    }

    /** What one file offers, in a card of its own or in a group's list. */
    private fun fileMenu(view: SendView, f: FileView): List<RowMenuEntry> = buildList {
        val received = !view.sentFromHere && f.status == FileStatus.Delivered
        if (received && isDesktop) {
            add(RowMenuEntry("Show in folder", Phosphor.FolderOpen) { model.showInFolder(f.file) })
            add(RowMenuEntry("Move to…", Phosphor.Folder) { moveTo(f.file) })
        }
        if (f.file.state == SentFile.OPEN) add(RowMenuEntry("Cancel", Phosphor.X) { model.cancel(f.file) })
    }

    private fun deleteEntry(view: SendView, f: FileView): RowMenuEntry? =
        RowMenuEntry("Delete file from this device", Phosphor.Trash, destructive = true) { askToDelete(f.file, view.otherDevice) }
            .takeIf { !view.sentFromHere && f.status == FileStatus.Delivered }

    fun cardMenu(view: SendView): List<RowMenuEntry> = buildList {
        val one = view.files.singleOrNull()
        if (one != null) addAll(fileMenu(view, one)) else {
            if (view.action == FileAction.SHOW_IN_FOLDER) add(RowMenuEntry("Show in folder", Phosphor.FolderOpen) { run(FileAction.SHOW_IN_FOLDER, view, view.files[0].file) })
            if (view.unfinished) add(RowMenuEntry("Cancel", Phosphor.X) { model.cancel(view.send) })
        }
        add(RowMenuEntry("Remove card", Phosphor.Rows) { this@FileCardActions.remove(view) })
        one?.let { deleteEntry(view, it) }?.let { add(it) }
    }

    fun rowMenu(view: SendView, f: FileView): List<RowMenuEntry> = fileMenu(view, f) + listOfNotNull(deleteEntry(view, f))
}

@Composable
fun rememberFileCardActions(model: FilesModel, toasts: ToastQueue): FileCardActions {
    // Kept by id: Android can restart omanote while its picker is open.
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<SentFile?>(null) }
    var deleting by remember { mutableStateOf<Pair<SentFile, String>?>(null) }
    val pick = rememberFilesPicker(multiple = false) { at -> picking?.let { id -> at.firstOrNull()?.let { model.pickAgain(id, it) } }; picking = null }
    val pickFolder = rememberFolderPicker("Move to") { folder -> moving?.let { model.moveTo(it, folder) }; moving = null }
    deleting?.let { (file, other) ->
        ConfirmDialog(
            title = "Delete ${ToastQueue.truncateForToast(file.name, 40)}?",
            message = "It's deleted from this ${forDevice("phone", "computer")} for good. The copy on $other stays.",
            actions = listOf(
                DialogAction("Keep", ButtonVariant.Ghost) { deleting = null },
                DialogAction("Delete file", ButtonVariant.Danger, tag = "delete-file") { deleting = null; model.deleteFile(file) },
            ),
            onDismiss = { deleting = null },
        )
    }
    return remember(model, toasts, pick, pickFolder) {
        FileCardActions(
            model,
            remove = { view ->
                model.remove(view.send) { cancelled, undo -> toasts.show(if (cancelled) "Cancelled and removed:" else "Removed card:", ToastQueue.truncateForToast(view.title), "Undo", undo) }
            },
            pickAgain = { picking = it.id; pick() },
            moveTo = { moving = it; pickFolder() },
            askToDelete = { file, other -> deleting = file to other },
        )
    }
}

/**
 * Files sent together (the look: specs/assets/2026-12-24-file-sending-lab.html): what they are, and one
 * quiet line for how they're doing. Its height stays the same from waiting to delivered; progress is a
 * thin line along its foot. [boxed] on the canvas; a plain line on the Files page.
 */
@Composable
fun FileCard(send: FileSend, actions: FileCardActions, boxed: Boolean = true) {
    val c = Omanote.colors
    val views = remember(send, actions.model) { actions.model.views(send) }
    val view by views.collectAsState(remember(send) { actions.model.view(send) })
    var open by rememberSaveable(send.sendId) { mutableStateOf(false) }
    val group = view.files.size > 1
    val menu = actions.cardMenu(view)
    val side = if (boxed) 12.dp else 0.dp
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("file-card")
            .hoverable(hover)
            .then(if (boxed) Modifier.clip(RoundedCornerShape(SurfaceRadius)).background(c.surface).border(1.dp, c.line, RoundedCornerShape(SurfaceRadius)) else Modifier)
            .progressLine(view.progress, c.ink, if (boxed) null else c.line),
    ) {
        GestureRow(
            onDelete = { actions.remove(view) }, menu = menu, deleteLabel = "Remove card",
            onClick = { if (group) open = !open else if (view.files[0].status != FileStatus.Missing) actions.model.open(view.files[0].file) },
        ) {
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = side, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(view.files.singleOrNull(), iconFor(view), view.off)
                    Words(view.title, view.line, view.warn, view.off, Modifier.weight(1f))
                    if (isDesktop) More(menu, shown = hovered)
                    view.action?.let { a -> CardButton(a.label) { actions.run(a, view, view.files[0].file) } }
                }
                if (view.photos) Strip(view, actions, Modifier.padding(start = if (boxed) 12.dp else 48.dp, end = side, bottom = 12.dp)) { open = true }
            }
        }
        AnimatedVisibility(open && group, enter = fadeIn(tween(180)) + expandVertically(tween(220)), exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
            Column(Modifier.testTag("file-list")) {
                for (f in view.files) androidx.compose.runtime.key(f.file.id) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    val rowMenu = actions.rowMenu(view, f)
                    val rowHover = remember { MutableInteractionSource() }
                    val rowHovered by rowHover.collectIsHoveredAsState()
                    GestureRow(onDelete = null, menu = rowMenu, onClick = { if (f.status != FileStatus.Missing) actions.model.open(f.file) }) {
                        Row(Modifier.fillMaxWidth().hoverable(rowHover).heightIn(min = 52.dp).padding(horizontal = side, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Tile(f, iconFor(f.file), f.off)
                            Words(f.file.name, f.line, f.warn, f.off, Modifier.weight(1f))
                            if (isDesktop && rowMenu.isNotEmpty()) More(rowMenu, shown = rowHovered)
                            f.action?.let { a -> CardButton(a.label) { actions.run(a, view, f.file) } }
                        }
                    }
                }
            }
        }
    }
}

/** Progress along the foot, over the hairline a boxless row has there ([rule]). */
@Composable
internal fun Modifier.progressLine(progress: Float?, ink: Color, rule: Color?): Modifier {
    val at by animateFloatAsState(progress ?: 0f, tween(if (progress == null) 0 else 500, easing = LinearEasing), label = "file-progress")
    return drawWithContent {
        drawContent()
        val h = 1.dp.toPx()
        if (rule != null) drawRect(rule, Offset(0f, size.height - h), Size(size.width, h))
        if (progress != null) drawRect(ink, Offset(0f, size.height - 2 * h), Size(size.width * at, 2 * h))
    }
}

@Composable
private fun Words(title: String, line: String, warn: Boolean, off: Boolean, modifier: Modifier) {
    val c = Omanote.colors
    Column(modifier) {
        Text(title, Modifier.alpha(if (off) 0.55f else 1f), color = c.ink, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // A problem is never cut short: it may take a second line, which fits the row's height.
        Text(line, color = if (warn) c.warningInk else c.inkFaint, fontSize = 12.sp, lineHeight = 16.sp, maxLines = if (warn) 2 else 1, overflow = TextOverflow.Ellipsis, style = androidx.compose.material3.LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
    }
}

/** The file's picture, or an icon for its kind. */
@Composable
private fun Tile(f: FileView?, icon: ImageVector, off: Boolean) {
    val c = Omanote.colors
    Box(Modifier.size(36.dp).alpha(if (off) 0.55f else 1f).clip(RoundedCornerShape(Radius.appField)).background(c.surfaceMuted), contentAlignment = Alignment.Center) { Picture(f, icon) }
}

/** [icon] until there's a picture to show, and wherever there never is one. */
@Composable
private fun Picture(f: FileView?, icon: ImageVector) {
    val at = f?.place?.takeIf { f.file.isPicture && f.status != FileStatus.Gone && f.status != FileStatus.Missing }
    var failed by remember(at) { mutableStateOf(false) }
    if (at == null || failed) Icon(icon, null, Modifier.size(16.dp), tint = Omanote.colors.inkFaint)
    else FileThumbnail(at, Modifier.fillMaxSize(), onError = { failed = true })
}

/** Up to four of the pictures; the last says how many more there are. */
@Composable
private fun Strip(view: SendView, actions: FileCardActions, modifier: Modifier, onMore: () -> Unit) {
    val more = view.files.size - 4
    Row(modifier.fillMaxWidth().testTag("file-strip"), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(4) { i ->
            val f = view.files.getOrNull(i)
            if (f == null) { Spacer(Modifier.weight(1f)); return@repeat }
            val last = i == 3 && more > 0
            Box(
                Modifier.weight(1f).aspectRatio(4f / 3f).clip(RoundedCornerShape(Radius.appField)).background(Omanote.colors.surfaceMuted)
                    .clickable(role = Role.Button) { if (last) onMore() else actions.model.open(f.file) }
                    .semantics { contentDescription = if (last) "Show all ${view.files.size}" else f.file.name },
                contentAlignment = Alignment.Center,
            ) {
                Picture(f, Phosphor.Image)
                if (last) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    Text("+${more + 1}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** The card's one button: small and outlined, so the file's name stays first. */
@Composable
private fun CardButton(label: String, onClick: () -> Unit) {
    val c = Omanote.colors
    val shape = RoundedCornerShape(SurfaceRadius)
    Box(Modifier.clip(shape).border(1.dp, c.line, shape).clickable(role = Role.Button, onClick = onClick).heightIn(min = if (isDesktop) 32.dp else 40.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** The menu by mouse: there while its row is hovered, or it's reached with Tab; its place is always kept. */
@Composable
private fun More(menu: List<RowMenuEntry>, shown: Boolean) {
    val c = Omanote.colors
    var open by remember { mutableStateOf(false) }
    val at = remember { MutableInteractionSource() }
    val hovered by at.collectIsHoveredAsState()
    val focused by at.collectIsFocusedAsState()
    Box(
        Modifier.size(32.dp).alpha(if (shown || open || focused) 1f else 0f).clip(CircleShape)
            .background(if (hovered || open) c.ink.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(interactionSource = at, indication = LocalIndication.current, role = Role.Button) { open = true }
            .semantics { contentDescription = "More actions" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Phosphor.DotsThree, null, Modifier.size(18.dp), tint = if (hovered || open) c.ink else c.inkFaint)
        HoverTip("More actions", hovered && !open)
    }
    if (open) MenuDrawer("Actions", menu.map { DrawerItem(it.label, it.icon, it.destructive, onClick = it.onClick) }, onDismiss = { open = false })
}

private fun iconFor(view: SendView): ImageVector = when {
    view.files.size == 1 -> iconFor(view.files[0].file)
    view.photos -> Phosphor.Image
    view.files.all { it.file.mimeType.startsWith("video/") } -> Phosphor.FilmStrip
    else -> Phosphor.Copy
}

private fun iconFor(file: SentFile): ImageVector = when (file.mimeType.substringBefore('/')) {
    "image" -> Phosphor.Image
    "video" -> Phosphor.FilmStrip
    "audio" -> Phosphor.MusicNotes
    else -> Phosphor.FileText
}
