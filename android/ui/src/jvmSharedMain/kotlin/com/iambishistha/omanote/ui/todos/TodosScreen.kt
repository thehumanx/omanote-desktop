package com.iambishistha.omanote.ui.todos

import com.iambishistha.omanote.ui.components.tagBackgrounds
import androidx.compose.foundation.lazy.items
import com.iambishistha.omanote.ui.todo.onFirstLine
import com.iambishistha.omanote.ui.components.scrollEdgeFade
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import com.iambishistha.omanote.ui.components.LocalClock
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.iambishistha.omanote.domain.StackEntry
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.activeStack
import com.iambishistha.omanote.domain.doneStack
import com.iambishistha.omanote.domain.formatCount
import com.iambishistha.omanote.domain.formatDueChip
import com.iambishistha.omanote.domain.formatFolderUpdated
import com.iambishistha.omanote.domain.getLiveOccurrenceDateKey
import com.iambishistha.omanote.domain.groupByPinned
import com.iambishistha.omanote.domain.isClosedSeriesMaster
import com.iambishistha.omanote.domain.isRecurringMaster
import com.iambishistha.omanote.domain.makeVirtualOccurrenceId
import com.iambishistha.omanote.domain.todoPreviewBucket
import com.iambishistha.omanote.domain.todoPreviewOrder
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.FolderIconView
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.folders.DeleteFolderDialog
import com.iambishistha.omanote.ui.folders.FolderDialog
import com.iambishistha.omanote.ui.folders.FolderGallery
import com.iambishistha.omanote.ui.folders.FolderGalleryCard
import com.iambishistha.omanote.ui.folders.FolderMenuEntry
import com.iambishistha.omanote.ui.folders.GallerySort
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.fade
import com.iambishistha.omanote.ui.components.dashedBorder
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.todo.MenuItem
import com.iambishistha.omanote.ui.todo.RecurringDeleteDialog
import com.iambishistha.omanote.ui.todo.TodoCheckmark
import com.iambishistha.omanote.ui.todo.TodoEditorSheet
import com.iambishistha.omanote.ui.todo.TodoRow
import kotlinx.coroutines.launch

/** FOLDER_CARD_ROW_LIMIT: a gallery card shows three rows, then "+N more". */
private const val CARD_ROWS = 3

/** The Todos tab: the folder gallery, or one folder's Active / Done list (the web's mobile drawer). */
@Composable
fun TodosScreen(
    model: TodosModel,
    folderId: String?,
    toasts: ToastQueue,
    onOpenFolder: (String) -> Unit,
    onAddTodo: (folderName: String) -> Unit,
    /** Back out of the open folder (the panel's back button, edge swipe, a tap on the gallery behind). */
    onCloseFolder: () -> Unit = {},
) {
    val state by model.state.collectAsState()
    val prompt by model.recurringDelete.collectAsState()
    var edit by remember { mutableStateOf<FolderEdit?>(null) }
    val onEdit = { e: FolderEdit -> edit = e }
    val card = folderId?.let { id -> state.cards.firstOrNull { it.folder.id == id } }
    // A folder opens in place: its card grows to hold its todos (spec: folders open in place).
    FolderGallery(model, state, onOpenFolder, onEdit, openId = card?.folder?.id, onClose = onCloseFolder) { open, size ->
        FolderContents(model, open, state.todayKey, toasts, onAddTodo, size)
    }

    TodoFolderDialogs(model, edit, onDone = { edit = null }, onDeleted = { if (folderId == it) onCloseFolder() })

    prompt?.let {
        val deleted = { title: String, undo: () -> Unit -> toasts.showDeleted("todo", title, undo) }
        RecurringDeleteDialog(it.title, onThisDay = { model.deleteScope("day", onDeleted = deleted) }, onThisAndFuture = { model.deleteScope("future", onDeleted = deleted) }, onAll = { model.deleteScope("all", onDeleted = deleted) }, onClose = { model.recurringDelete.value = null })
    }
    TodoEditorHost(model)
}

/** The open todo's editor, for the screens that open todos from the Todos model (Todos, the week in Events). */
@Composable
fun TodoEditorHost(model: TodosModel) {
    val state by model.state.collectAsState()
    val editing by model.editing.collectAsState()
    editing?.let { todo ->
        TodoEditorSheet(
            todo = todo,
            folders = state.cards.map { it.folder },
            selectedDateKey = todo.dueDateKey ?: todo.createdDateKey,
            now = LocalClock.current.now(),
            zone = LocalClock.current.zone,
            onSave = { model.save(todo.id, it) },
            onToggle = { model.toggleFromEditor(it) },
            onClose = { model.editing.value = null },
        )
    }
}

/** The folder dialogs (new, edit, delete), for the Todos screen and a folder open on the canvas. */
@Composable
private fun TodoFolderDialogs(model: TodosModel, edit: FolderEdit?, onDone: () -> Unit, onDeleted: (folderId: String) -> Unit) {
    val scope = rememberCoroutineScope()
    var error by remember(edit) { mutableStateOf<String?>(null) }
    when (val e = edit) {
        FolderEdit.New -> FolderDialog("New folder", "", null, null, error, onSave = { name, icon, color ->
            scope.launch { error = model.createFolder(name, icon, color); if (error == null) onDone() }
        }, onDismiss = onDone)
        is FolderEdit.Rename -> FolderDialog("Edit folder", e.card.folder.name, e.card.folder.icon, e.card.folder.color, error, onSave = { name, icon, color ->
            scope.launch {
                error = model.renameFolder(e.card.folder.id, name) ?: model.setAppearance(e.card.folder.id, icon, color)
                if (error == null) onDone()
            }
        }, onDismiss = onDone)
        is FolderEdit.Delete -> {
            DeleteFolderDialog(
                e.card.folder.name,
                e.card.items.count { it.deletedAt == null && it.recurringSourceId == null },
                onDeleteFolderOnly = if (e.card.folder.name.trim().equals(com.iambishistha.omanote.data.todo.TodoActions.DEFAULT_TODO_FOLDER_NAME, ignoreCase = true)) null
                else ({ model.deleteFolder(e.card.folder.id, withTodos = false); onDone(); onDeleted(e.card.folder.id) }),
                onDeleteWithItems = { model.deleteFolder(e.card.folder.id, withTodos = true); onDone(); onDeleted(e.card.folder.id) },
                onDismiss = onDone,
            )
        }
        null -> Unit
    }
}

private sealed interface FolderEdit {
    data object New : FolderEdit
    data class Rename(val card: FolderCard) : FolderEdit
    data class Delete(val card: FolderCard) : FolderEdit
}

@Composable
private fun FolderGallery(
    model: TodosModel,
    state: TodosState,
    onOpenFolder: (String) -> Unit,
    onEdit: (FolderEdit) -> Unit,
    openId: String? = null,
    onClose: () -> Unit = {},
    expanded: @Composable (FolderCard, Modifier) -> Unit = { _, _ -> },
) {
    val sort by model.sort.collectAsState()
    val groups = groupByPinned(state.cards) { it.folder.pinned == true }
    val keys = FolderSortKey.entries
    val viewModes = com.iambishistha.omanote.ui.folders.LocalFolderViewModes.current
    val viewMode by (viewModes?.mode(com.iambishistha.omanote.ui.folders.FolderViewKeys.TODOS) ?: kotlinx.coroutines.flow.MutableStateFlow(com.iambishistha.omanote.ui.folders.FolderViewMode.List)).collectAsState()

    FolderGallery(
        pinned = groups.pinned,
        unpinned = groups.unpinned,
        sort = GallerySort(sort.key.label, sort.descending, keys.map { it.label }, keys.map { it.icon }) { model.pickSort(keys[it]) },
        viewMode = viewMode,
        onViewMode = { viewModes?.set(com.iambishistha.omanote.ui.folders.FolderViewKeys.TODOS, it) },
        openKey = openId,
        keyOf = { it.folder.id },
        onClose = onClose,
        menuOf = { todoFolderMenu(model, it, onEdit) },
        expanded = expanded,
        row = { card ->
            com.iambishistha.omanote.ui.folders.FolderListRow(card.folder.name, card.folder.icon, card.folder.color, onOpen = { onOpenFolder(card.folder.id) }) {
                com.iambishistha.omanote.ui.folders.TodoProgressBadge(card.done, card.total)
            }
        },
    ) { card -> FolderCardView(model, card, state.todayKey, onOpenFolder, onEdit) }

}

/** A folder's actions, in the card's "…" menu and the open folder's header. */
private fun todoFolderMenu(model: TodosModel, card: FolderCard, onEdit: (FolderEdit) -> Unit, pin: Boolean = true): List<FolderMenuEntry> {
    val folder = card.folder
    val pinned = folder.pinned == true
    return buildList {
        add(FolderMenuEntry(Phosphor.PencilSimple, "Edit") { onEdit(FolderEdit.Rename(card)) })
        if (pin) add(FolderMenuEntry(if (pinned) Phosphor.PushPinSlash else Phosphor.PushPin, if (pinned) "Unpin this folder" else "Pin this folder") { model.setPinned(folder.id, !pinned) })
        if (folder.id != TodosModel.OTHERS_PLACEHOLDER_ID) add(FolderMenuEntry(Phosphor.Trash, "Delete folder", destructive = true) { onEdit(FolderEdit.Delete(card)) })
    }
}

private data class PreviewRow(val todo: Todo, val checked: Boolean, val toggleId: String, val chip: String)

/** TodoFolderPreview's `toRow`: a series row stands for its current occurrence, checked once that day has a completion. */
private fun previewRow(todo: Todo, items: List<Todo>, todayKey: String): PreviewRow {
    val bucket = todoPreviewBucket(todo, todayKey)
    val chip = when (bucket) {
        "overdue" -> "Overdue"
        "today" -> formatDueChip(todo.dueDateKey, todo.dueTime, todayKey, null).ifEmpty { "Today" }
        "upcoming" -> formatDueChip(todo.dueDateKey, todo.dueTime, todayKey, null)
        else -> ""
    }
    if (!isRecurringMaster(todo)) return PreviewRow(todo, todo.status == "done", todo.id, chip)
    val due = todo.dueDateKey
    val occurrence = if (due != null && due > todayKey) due else getLiveOccurrenceDateKey(todo, todayKey) ?: todayKey
    val clone = items.firstOrNull { it.recurringSourceId == todo.id && it.dueDateKey == occurrence && it.deletedAt == null }
    return PreviewRow(todo, clone != null, clone?.id ?: makeVirtualOccurrenceId(todo.id, occurrence), chip)
}

@Composable
private fun FolderCardView(model: TodosModel, card: FolderCard, todayKey: String, onOpenFolder: (String) -> Unit, onEdit: (FolderEdit) -> Unit) {
    val c = Omanote.colors
    val folder = card.folder
    val style = folderColorStyle(c, folder.color)
    val ordered = todoPreviewOrder(card.items, todayKey)
    val rows = ordered.take(CARD_ROWS).map { previewRow(it, card.items, todayKey) }
    val menu = todoFolderMenu(model, card, onEdit)
    FolderGalleryCard(folder.name, folder.icon, folder.color, menu, onOpen = { onOpenFolder(folder.id) }, badge = { com.iambishistha.omanote.ui.folders.TodoProgressBadge(card.done, card.total) }) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (rows.isEmpty()) Text("No todos yet", color = c.inkFaint, fontSize = 14.sp)
            rows.forEachIndexed { i, row ->
                if (i > 0) com.iambishistha.omanote.ui.canvas.DottedRule()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val firstLine = com.iambishistha.omanote.ui.todo.rememberFirstLine()
                    TodoCheckmark(checked = row.checked, onClick = { model.toggleId(row.toggleId) }, modifier = Modifier.size(28.dp).then(onFirstLine(14.sp, firstLine)))
                    // The title as rows show it: a [label](url) link reads as its label, not markup.
                    val titleTags = com.iambishistha.omanote.ui.components.rememberTagLayout()
                    Text(
                        com.iambishistha.omanote.ui.components.richTextAnnotated(row.todo.title),
                        Modifier.weight(1f).alignBy(androidx.compose.ui.layout.FirstBaseline).tagBackgrounds(titleTags),
                        color = if (row.checked) c.inkFaint else c.ink,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (row.checked) TextDecoration.LineThrough else null,
                        onTextLayout = { firstLine.onTextLayout(it); titleTags.onLayout(it) },
                    )
                    if (row.chip.isNotEmpty()) Text(row.chip, Modifier.alignBy(androidx.compose.ui.layout.FirstBaseline), color = c.inkFaint, fontSize = 12.sp)
                }
            }
            val more = ordered.size - rows.size
            if (more > 0) Text("+${"%,d".format(more)} more", color = c.inkFaint, fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(formatFolderUpdated(card.lastUpdated, LocalClock.current.now(), LocalClock.current.zone), Modifier.weight(1f), color = c.inkFaint, fontSize = 12.sp, maxLines = 1)
            val fraction = if (card.total > 0) card.done.toFloat() / card.total else 0f
            Box(
                Modifier
                    .width(56.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(c.surfaceMuted)
                    .semantics {
                        contentDescription = "${folder.name.ifEmpty { "Folder" }} progress"
                        progressBarRangeInfo = ProgressBarRangeInfo(card.done.toFloat(), 0f..card.total.toFloat().coerceAtLeast(1f))
                    },
            ) {
                Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(CircleShape).background(style?.ink ?: c.inkMuted))
            }
        }
    }
}

/**
 * An open folder's todos, in its lifted card: the Active / Done switch (with counts), then the same
 * sections the folder page had, drawn lazily and scrolling inside the card ([size] says how tall
 * it may grow). The shell's pill says "Add to <folder>".
 */
@Composable
private fun FolderContents(model: TodosModel, card: FolderCard, todayKey: String, toasts: ToastQueue, onAddTodo: (String) -> Unit, size: Modifier) {
    val c = Omanote.colors
    val doneTab by model.doneTab.collectAsState()
    val exiting by model.exiting.collectAsState()
    val now = LocalClock.current.now()
    val zone = LocalClock.current.zone
    val byId = card.items.associateBy { it.id }
    // A row ticked a moment ago stays in Active, checked, until its exit finishes.
    val activeView = card.items.map { if (it.id in exiting) it.copy(status = "open") else it }
    val pendingCount = activeView.count { it.status == "open" }
    val doneCount = card.items.count { it.status == "done" && !isClosedSeriesMaster(it) && it.id !in exiting }
    val onDelete = { todo: Todo -> model.delete(todo) { title, undo -> toasts.showDeleted("todo", title, undo) }; Unit }
    val stack = if (doneTab) doneStack(card.items.filter { it.id !in exiting }, now, zone) else activeStack(activeView, now, zone)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    com.iambishistha.omanote.platform.ScrollProbe("todos-folder", list)
    androidx.compose.foundation.lazy.LazyColumn(
        size.scrollEdgeFade(list, top = 24.dp, bottom = 24.dp),
        state = list,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = com.iambishistha.omanote.ui.folders.LocalLiftedListEnd.current),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "switch") {
            com.iambishistha.omanote.ui.components.ChromeSegmented(
                items = listOf(
                    com.iambishistha.omanote.ui.components.ChromeSegment("active", "Active $pendingCount"),
                    com.iambishistha.omanote.ui.components.ChromeSegment("done", "Done $doneCount"),
                ),
                activeKey = if (doneTab) "done" else "active",
                onChange = { model.doneTab.value = it == "done" },
                label = "Show active or done todos",
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (!doneTab && pendingCount == 0) {
            item(key = "empty") { EmptyBlock("No open todos.", "Todos you add on any day show up here.", "Add todo") { onAddTodo(card.folder.name) } }
        } else if (doneTab && stack.isEmpty()) {
            item(key = "empty-done") { EmptyBlock("Nothing ticked off yet", "Todos you tick off show up here.", null) {} }
        }
        if (!doneTab) {
            // Active is one list, in the order the sections had (overdue, today, later), without
            // their headings: each row already says when it's due.
            val rows = stack.filterIsInstance<StackEntry.Section>().flatMap { entry -> entry.items.map { entry.title to it } }
            itemsIndexed(rows, key = { _, (title, it) -> "$title-${it.id}-${it.dueDateKey}-${it.completedAt}" }) { i, (_, todo) ->
                Column {
                    if (i > 0) com.iambishistha.omanote.ui.canvas.DottedRule(Modifier.padding(bottom = 6.dp))
                    TodoRow(byId[todo.id] ?: todo, todayKey, todayKey, onToggle = { model.toggle(it) }, onOpenEditor = { model.openEditor(it) }, onDelete = onDelete)
                }
            }
        } else for (entry in stack) {
            when (entry) {
                StackEntry.TodayEmpty -> Unit
                is StackEntry.Section -> {
                    // Done is grouped by due day: its heading names the date, then how long ago.
                    val doneDay = entry.key.takeIf { it.startsWith("done-") }?.removePrefix("done-")
                    val heading = doneDay?.let { "${com.iambishistha.omanote.domain.formatLongDateKey(it)} · ${entry.title}" } ?: entry.title
                    item(key = "h-${entry.title}") { Text(heading, Modifier.padding(top = 10.dp), color = c.inkFaint, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    // Rows in a section are split by the same dotted rule as the canvas's overdues.
                    itemsIndexed(entry.items, key = { _, it -> "${entry.title}-${it.id}-${it.dueDateKey}-${it.completedAt}" }) { i, todo ->
                        Column {
                            if (i > 0) com.iambishistha.omanote.ui.canvas.DottedRule(Modifier.padding(bottom = 6.dp))
                            TodoRow(todo, todayKey, todayKey, onToggle = { model.toggle(it) }, onOpenEditor = { model.openEditor(it) }, onDelete = onDelete, doneUnder = doneDay)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val c = Omanote.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = c.inkFaint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

/** EmptyState. */
@Composable
private fun EmptyBlock(title: String, description: String, action: String?, onAction: () -> Unit) {
    val c = Omanote.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(description, color = c.inkFaint, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) OButton(action, onAction, variant = ButtonVariant.Soft)
    }
}

/** A Todos folder lifted over another screen (the canvas): its card, holding its todos. */
@Composable
fun TodoFolderPanel(model: TodosModel, folderId: String, toasts: ToastQueue, onAddTodo: (String) -> Unit, onClose: () -> Unit) {
    val state by model.state.collectAsState()
    var edit by remember { mutableStateOf<FolderEdit?>(null) }
    TodoFolderDialogs(model, edit, onDone = { edit = null }, onDeleted = { onClose() })
    val card = state.cards.firstOrNull { it.folder.id == folderId } ?: return
    com.iambishistha.omanote.ui.folders.FolderPanel(
        card.folder.name, card.folder.icon, card.folder.color, todoFolderMenu(model, card, { edit = it }, pin = false), onClose,
        badge = { com.iambishistha.omanote.ui.folders.TodoProgressBadge(card.done, card.total) },
    ) { m -> FolderContents(model, card, state.todayKey, toasts, onAddTodo, m) }
}

/** A Todos folder lifted over another screen (the canvas), when the window has no room for the panel. */
@Composable
fun TodoFolderLifted(model: TodosModel, folderId: String, toasts: ToastQueue, onAddTodo: (String) -> Unit, lifted: com.iambishistha.omanote.ui.folders.LiftedFolder) {
    val state by model.state.collectAsState()
    var edit by remember { mutableStateOf<FolderEdit?>(null) }
    // Edit and delete without leaving the canvas; pinning is for the Todos screen's own order.
    TodoFolderDialogs(model, edit, onDone = { edit = null }, onDeleted = { lifted.close() })
    val card = state.cards.firstOrNull { it.folder.id == folderId } ?: return
    val slot = com.iambishistha.omanote.ui.folders.OpenFolderSlot(lifted.open, { m -> FolderContents(model, card, state.todayKey, toasts, onAddTodo, m) }, lifted.close, lifted.room, lifted.lift)
    androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.folders.LocalOpenFolder provides slot) {
        FolderGalleryCard(card.folder.name, card.folder.icon, card.folder.color, todoFolderMenu(model, card, { edit = it }, pin = false), onOpen = {}, badge = { com.iambishistha.omanote.ui.folders.TodoProgressBadge(card.done, card.total) }) {}
    }
}
