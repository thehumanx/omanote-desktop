package com.iambishistha.omanote.ui.notes

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.iambishistha.omanote.ui.components.scrollEdgeFade
import com.iambishistha.omanote.ui.shell.aboveBottomNav
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.iambishistha.omanote.domain.UNCATEGORIZED_FOLDER_LABEL
import com.iambishistha.omanote.domain.formatFolderUpdated
import com.iambishistha.omanote.domain.groupByPinned
import com.iambishistha.omanote.domain.noteFirstLine
import com.iambishistha.omanote.domain.notePreviewOrder
import com.iambishistha.omanote.ui.components.FolderIconView
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.folders.DeleteFolderDialog
import com.iambishistha.omanote.ui.folders.FolderDialog
import com.iambishistha.omanote.ui.folders.FolderGallery
import com.iambishistha.omanote.ui.folders.FolderGalleryCard
import com.iambishistha.omanote.ui.folders.FolderMenuEntry
import com.iambishistha.omanote.ui.folders.GallerySort
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.todo.MenuItem
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val CARD_ROWS = 3

private sealed interface NoteFolderEdit {
    data object New : NoteFolderEdit
    data class Rename(val row: NoteFolderRow) : NoteFolderEdit
    data class Delete(val row: NoteFolderRow) : NoteFolderEdit
}

/** The Notes tab (NotesScreen.tsx at 375px): the folder gallery, or one folder's notes (the mobile drawer). */
@Composable
fun NotesScreen(
    model: NotesModel,
    folderName: String?,
    toasts: ToastQueue,
    onOpenFolder: (String) -> Unit,
    onAddNote: (folderName: String?) -> Unit,
    /** The open folder was renamed (its new name) or deleted (null): replace its route rather than stacking another. */
    onFolderChanged: (String?) -> Unit = {},
    /** Back out of the open folder (the panel's back button, edge swipe, a tap on the gallery behind). */
    onCloseFolder: () -> Unit = {},
) {
    val state by model.state.collectAsState()
    var edit by remember { mutableStateOf<NoteFolderEdit?>(null) }
    val row = folderName?.let { state.row(it) }
    // A folder opens in place: its card grows to hold its notes (spec: folders open in place).
    Gallery(model, state, onOpenFolder, onEdit = { edit = it }, openName = row?.name, onClose = onCloseFolder) { open, size ->
        FolderContents(model, open, toasts, size)
    }

    NoteFolderDialogs(model, edit, onDone = { edit = null }, onRenamed = { if (folderName != null) onFolderChanged(it) }, onDeleted = { if (folderName != null) onFolderChanged(null) })
}

/** The folder dialogs (new, edit, delete), for the Notes screen and a folder open on the canvas. */
@Composable
private fun NoteFolderDialogs(model: NotesModel, edit: NoteFolderEdit?, onDone: () -> Unit, onRenamed: (String) -> Unit, onDeleted: () -> Unit) {
    val scope = rememberCoroutineScope()
    var error by remember(edit) { mutableStateOf<String?>(null) }
    when (val e = edit) {
        NoteFolderEdit.New -> FolderDialog("New folder", "", null, null, error, onSave = { name, icon, color ->
            scope.launch { error = model.createFolder(name, icon, color); if (error == null) onDone() }
        }, onDismiss = onDone)
        is NoteFolderEdit.Rename -> FolderDialog("Edit folder", e.row.name, e.row.folder?.icon, e.row.folder?.color, error, onSave = { name, icon, color ->
            scope.launch {
                error = model.updateFolder(e.row.id!!, name, icon, color)
                if (error == null) {
                    onDone()
                    onRenamed(name.trim())
                }
            }
        }, onDismiss = onDone)
        is NoteFolderEdit.Delete -> DeleteFolderDialog(
            e.row.name,
            e.row.notes.size,
            onDeleteFolderOnly = { model.deleteFolder(e.row.id!!, withNotes = false); onDone(); onDeleted() },
            onDeleteWithItems = { model.deleteFolder(e.row.id!!, withNotes = true); onDone(); onDeleted() },
            onDismiss = onDone,
            noun = "notes",
            fallback = UNCATEGORIZED_FOLDER_LABEL,
        )
        null -> Unit
    }
}

private fun menuFor(model: NotesModel, row: NoteFolderRow, onEdit: (NoteFolderEdit) -> Unit, pin: Boolean = true): List<FolderMenuEntry> {
    val folder = row.folder ?: return emptyList()
    val pinned = folder.pinned == true
    return buildList {
        add(FolderMenuEntry(Phosphor.PencilSimple, "Edit") { onEdit(NoteFolderEdit.Rename(row)) })
        if (pin) add(FolderMenuEntry(if (pinned) Phosphor.PushPinSlash else Phosphor.PushPin, if (pinned) "Unpin this folder" else "Pin this folder") { model.setPinned(folder.id, !pinned) })
        add(FolderMenuEntry(Phosphor.Trash, "Delete folder", destructive = true) { onEdit(NoteFolderEdit.Delete(row)) })
    }
}

@Composable
private fun Gallery(
    model: NotesModel,
    state: NotesState,
    onOpenFolder: (String) -> Unit,
    onEdit: (NoteFolderEdit) -> Unit,
    openName: String? = null,
    onClose: () -> Unit = {},
    expanded: @Composable (NoteFolderRow, Modifier) -> Unit = { _, _ -> },
) {
    val c = Omanote.colors
    val sort by model.sort.collectAsState()
    val search by model.search.collectAsState()
    val groups = groupByPinned(state.rows) { it.folder?.pinned == true }
    val keys = NoteFolderSortKey.entries
    val viewModes = com.iambishistha.omanote.ui.folders.LocalFolderViewModes.current
    val viewMode by (viewModes?.mode(com.iambishistha.omanote.ui.folders.FolderViewKeys.NOTES) ?: kotlinx.coroutines.flow.MutableStateFlow(com.iambishistha.omanote.ui.folders.FolderViewMode.List)).collectAsState()
    FolderGallery(
        pinned = groups.pinned,
        unpinned = groups.unpinned,
        sort = GallerySort(sort.key.label, sort.descending, keys.map { it.label }, keys.map { it.icon }) { model.pickSort(keys[it]) },
        viewMode = viewMode,
        onViewMode = { viewModes?.set(com.iambishistha.omanote.ui.folders.FolderViewKeys.NOTES, it) },
        openKey = openName,
        keyOf = { it.name },
        onClose = onClose,
        menuOf = { menuFor(model, it, onEdit) },
        expanded = expanded,
        row = { row -> com.iambishistha.omanote.ui.folders.FolderListRow(row.name, row.folder?.icon, row.folder?.color, onOpen = { onOpenFolder(row.name) }) },
    ) { row ->
        val ordered = notePreviewOrder(row.notes)
        FolderGalleryCard(row.name, row.folder?.icon, row.folder?.color, menuFor(model, row, onEdit), onOpen = { onOpenFolder(row.name) }) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (ordered.isEmpty()) Text("No notes yet", color = c.inkFaint, fontSize = 14.sp)
                for (note in ordered.take(CARD_ROWS)) Text(noteFirstLine(note), color = c.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val more = ordered.size - CARD_ROWS
                if (more > 0) Text("+${"%,d".format(more)} more", color = c.inkFaint, fontSize = 12.sp)
            }
            Text(formatFolderUpdated(row.lastUpdated, LocalClock.current.now(), LocalClock.current.zone), color = c.inkFaint, fontSize = 12.sp, maxLines = 1)
        }
    }
}

private val FOLDER_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/**
 * An open folder's notes, in its lifted card: the folder's dates and counts, then its notes, each
 * editable in place, drawn lazily and scrolling inside the card ([size]). Tapping off the note
 * being edited saves it.
 */
@Composable
private fun FolderContents(model: NotesModel, row: NoteFolderRow, toasts: ToastQueue, size: Modifier) {
    val c = Omanote.colors
    val zone = LocalClock.current.zone
    val editingId by model.editingId.collectAsState()
    val notes = model.notesIn(row)
    val summary = model.summary(row)
    val editing = notes.firstOrNull { it.id == editingId }
    // Leaving the note being edited (back, or a tap outside it) saves it, as the web's outside click does.
    var pendingBody by remember(editingId) { mutableStateOf<String?>(null) }
    val leave = { editing?.let { model.save(it, pendingBody ?: it.body) } ?: Unit }
    val currentLeave by androidx.compose.runtime.rememberUpdatedState(leave)
    BackHandler(enabled = editing != null) { leave() }
    val fmt = { at: Long -> FOLDER_DATE.format(Instant.ofEpochMilli(at).atZone(zone)) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    com.iambishistha.omanote.platform.RecomposeProbe("FolderContents")
    com.iambishistha.omanote.platform.ScrollProbe("notes-folder", list)
    LazyColumn(
        size.scrollEdgeFade(list, top = 24.dp, bottom = 24.dp).pointerInput(Unit) {
            // A tap on the list outside the note being edited saves it. A pointer tap only: a
            // clickable also clicks on Space and Enter, so every space typed in the note (whose
            // keys pass up through this list) put the note down mid-sentence.
            detectTapGestures { currentLeave() }
        },
        state = list,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = com.iambishistha.omanote.ui.folders.LocalLiftedListEnd.current),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        summary?.let { s ->
            item(key = "summary") {
                Text(
                    "Created ${fmt(s.createdAt)} · Updated ${fmt(s.updatedAt)} · ${s.hashtagCount} ${if (s.hashtagCount == 1) "hashtag" else "hashtags"} · ${s.linkCount} ${if (s.linkCount == 1) "link" else "links"}",
                    Modifier.padding(bottom = 6.dp),
                    color = c.inkFaint,
                    fontSize = 11.sp,
                )
            }
        }
        if (notes.isEmpty()) {
            item(key = "empty") { Text("This folder is empty. Write a note into it, or move one here.", Modifier.padding(vertical = 12.dp), color = c.inkFaint, fontSize = 14.sp) }
        }
        items(notes, key = { it.id }) { note ->
            if (note.id == editingId) {
                NoteInlineEditor(note.body, onAutosave = { model.autosave(note, it) }, onChange = { pendingBody = it })
            } else {
                NoteCard(
                    note,
                    onEdit = { leave(); model.editingId.value = it.id },
                    onDelete = { n -> model.delete(n) { title, undo -> toasts.showDeleted("note", title, undo) } },
                )
            }
        }
    }
}

/** A Notes folder in the right panel: its notes under a page's header. */
@Composable
fun NoteFolderPanel(model: NotesModel, folderName: String, toasts: ToastQueue, onClose: () -> Unit, onRenamed: (String) -> Unit = {}) {
    val state by model.state.collectAsState()
    var edit by remember { mutableStateOf<NoteFolderEdit?>(null) }
    NoteFolderDialogs(model, edit, onDone = { edit = null }, onRenamed = onRenamed, onDeleted = onClose)
    val row = state.row(folderName) ?: return
    com.iambishistha.omanote.ui.folders.FolderPanel(row.name, row.folder?.icon, row.folder?.color, menuFor(model, row, { edit = it }, pin = false), onClose) { m ->
        FolderContents(model, row, toasts, m)
    }
}

/** A Notes folder lifted over another screen (the canvas): its card, holding its notes. */
@Composable
fun NoteFolderLifted(
    model: NotesModel,
    folderName: String,
    toasts: ToastQueue,
    lifted: com.iambishistha.omanote.ui.folders.LiftedFolder,
    /** The folder was renamed (its new name): the canvas keeps it open under that name. */
    onRenamed: (String) -> Unit = {},
) {
    val state by model.state.collectAsState()
    var edit by remember { mutableStateOf<NoteFolderEdit?>(null) }
    // Edit and delete without leaving the canvas; pinning is for the Notes screen's own order.
    NoteFolderDialogs(model, edit, onDone = { edit = null }, onRenamed = onRenamed, onDeleted = { lifted.close() })
    val row = state.row(folderName) ?: return
    val slot = com.iambishistha.omanote.ui.folders.OpenFolderSlot(lifted.open, { m -> FolderContents(model, row, toasts, m) }, lifted.close, lifted.room, lifted.lift)
    androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.folders.LocalOpenFolder provides slot) {
        FolderGalleryCard(row.name, row.folder?.icon, row.folder?.color, menuFor(model, row, { edit = it }, pin = false), onOpen = {}) {}
    }
}
