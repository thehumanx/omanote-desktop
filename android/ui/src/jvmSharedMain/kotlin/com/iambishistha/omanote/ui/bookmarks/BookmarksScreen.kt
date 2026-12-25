package com.iambishistha.omanote.ui.bookmarks

import com.iambishistha.omanote.ui.components.scrollEdgeFade
import com.iambishistha.omanote.ui.shell.aboveBottomNav
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.formatFolderUpdated
import com.iambishistha.omanote.domain.groupByPinned
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.FolderIconView
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.OButton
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

private sealed interface CategoryEdit {
    data object New : CategoryEdit
    data class Rename(val row: BookmarkRow) : CategoryEdit
    data class Delete(val row: BookmarkRow) : CategoryEdit
}

/** The Bookmarks tab (BookmarksScreen.tsx at 375px): the category gallery, or one category's bookmarks. */
@Composable
fun BookmarksScreen(
    model: BookmarksModel,
    categoryKey: String?,
    toasts: ToastQueue,
    onOpenCategory: (String) -> Unit,
    onAddBookmark: (categoryName: String?) -> Unit,
    onCategoryChanged: (String?) -> Unit = {},
    /** Back out of the open category (the panel's back button, edge swipe, a tap on the gallery behind). */
    onCloseCategory: () -> Unit = {},
) {
    val state by model.state.collectAsState()
    var edit by remember { mutableStateOf<CategoryEdit?>(null) }
    var editing by remember { mutableStateOf<Bookmark?>(null) }
    val scope = rememberCoroutineScope()
    val row = categoryKey?.let { state.row(it) }
    val onDelete = { b: Bookmark -> model.delete(b) { title, undo -> toasts.showDeleted("bookmark", title, undo) }; Unit }
    // A category opens in place: its card grows to hold its bookmarks (spec: folders open in place).
    Gallery(model, onOpenCategory, onEdit = { edit = it }, openKey = row?.key, onClose = onCloseCategory) { open, size ->
        CategoryContents(model, open, onEditBookmark = { editing = it }, onDelete = onDelete, size = size)
    }

    editing?.let { b ->
        BookmarkEditorSheet(
            b,
            state.categories,
            onSave = { url, categoryId -> model.save(b, url, categoryId); editing = null },
            onDelete = { onDelete(b); editing = null },
            onClose = { editing = null },
        )
    }
    CategoryDialogs(model, edit, onDone = { edit = null }, onDeleted = { if (categoryKey != null) onCategoryChanged(null) })
}

/** The category dialogs (new, edit, delete), for the Bookmarks screen and a category open on the canvas. */
@Composable
private fun CategoryDialogs(model: BookmarksModel, edit: CategoryEdit?, onDone: () -> Unit, onDeleted: () -> Unit) {
    val scope = rememberCoroutineScope()
    var error by remember(edit) { mutableStateOf<String?>(null) }
    when (val e = edit) {
        CategoryEdit.New -> FolderDialog("New category", "", null, null, error, onSave = { name, icon, color ->
            scope.launch { error = model.createCategory(name, icon, color); if (error == null) onDone() }
        }, onDismiss = onDone)
        is CategoryEdit.Rename -> FolderDialog("Edit category", e.row.name, e.row.category?.icon, e.row.category?.color, error, onSave = { name, icon, color ->
            scope.launch { error = model.updateCategory(e.row.category!!.id, name, icon, color); if (error == null) onDone() }
        }, onDismiss = onDone)
        is CategoryEdit.Delete -> DeleteFolderDialog(
            e.row.name,
            e.row.bookmarks.size,
            onDeleteFolderOnly = { model.deleteCategory(e.row.category!!.id, withBookmarks = false); onDone(); onDeleted() },
            onDeleteWithItems = { model.deleteCategory(e.row.category!!.id, withBookmarks = true); onDone(); onDeleted() },
            onDismiss = onDone,
            noun = "bookmarks",
            fallback = "Saved",
        )
        null -> Unit
    }
}

private fun menuFor(model: BookmarksModel, row: BookmarkRow, onEdit: (CategoryEdit) -> Unit, pin: Boolean = true): List<FolderMenuEntry> {
    val category = row.category ?: return emptyList()
    val pinned = category.pinned == true
    return buildList {
        if (!isSavedCategoryName(category.name)) add(FolderMenuEntry(Phosphor.PencilSimple, "Edit") { onEdit(CategoryEdit.Rename(row)) })
        if (pin) add(FolderMenuEntry(if (pinned) Phosphor.PushPinSlash else Phosphor.PushPin, if (pinned) "Unpin this category" else "Pin this category") { model.setPinned(category.id, !pinned) })
        add(FolderMenuEntry(Phosphor.Trash, "Delete category", destructive = true) { onEdit(CategoryEdit.Delete(row)) })
    }
}

@Composable
private fun Gallery(
    model: BookmarksModel,
    onOpenCategory: (String) -> Unit,
    onEdit: (CategoryEdit) -> Unit,
    openKey: String? = null,
    onClose: () -> Unit = {},
    expanded: @Composable (BookmarkRow, Modifier) -> Unit = { _, _ -> },
) {
    val c = Omanote.colors
    val state by model.state.collectAsState()
    val sort by model.sort.collectAsState()
    val search by model.search.collectAsState()
    val groups = groupByPinned(state.rows) { it.category?.pinned == true }
    val keys = BookmarkSortKey.entries
    val viewModes = com.iambishistha.omanote.ui.folders.LocalFolderViewModes.current
    val viewMode by (viewModes?.mode(com.iambishistha.omanote.ui.folders.FolderViewKeys.BOOKMARKS) ?: kotlinx.coroutines.flow.MutableStateFlow(com.iambishistha.omanote.ui.folders.FolderViewMode.List)).collectAsState()
    FolderGallery(
        pinned = groups.pinned,
        unpinned = groups.unpinned,
        sort = GallerySort(sort.key.label, sort.descending, keys.map { it.label }, keys.map { it.icon }) { model.pickSort(keys[it]) },
        viewMode = viewMode,
        onViewMode = { viewModes?.set(com.iambishistha.omanote.ui.folders.FolderViewKeys.BOOKMARKS, it) },
        openKey = openKey,
        keyOf = { it.key },
        onClose = onClose,
        menuOf = { menuFor(model, it, onEdit) },
        expanded = expanded,
        row = { row -> com.iambishistha.omanote.ui.folders.FolderListRow(row.name, row.category?.icon, row.category?.color, onOpen = { onOpenCategory(row.key) }) },
    ) { row ->
        val ordered = model.bookmarksIn(row, newest = true)
        FolderGalleryCard(row.name, row.category?.icon, row.category?.color, menuFor(model, row, onEdit), onOpen = { onOpenCategory(row.key) }) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (ordered.isEmpty()) Text("No bookmarks yet", color = c.inkFaint, fontSize = 14.sp)
                for (b in ordered.take(3)) Text(b.title.ifBlank { b.url }, color = c.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val more = ordered.size - 3
                if (more > 0) Text("+${"%,d".format(more)} more", color = c.inkFaint, fontSize = 12.sp)
            }
            Text(formatFolderUpdated(row.lastUpdated, LocalClock.current.now(), LocalClock.current.zone), color = c.inkFaint, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/**
 * An open category's bookmarks, in its lifted card: two cards across (thumbnail over details) with a
 * newest / oldest switch, drawn lazily and scrolling inside the card ([size]).
 */
@Composable
private fun CategoryContents(model: BookmarksModel, row: BookmarkRow, onEditBookmark: (Bookmark) -> Unit, onDelete: (Bookmark) -> Unit, size: Modifier) {
    val c = Omanote.colors
    val newest by model.newestFirst.collectAsState()
    val items = model.bookmarksIn(row, newest)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val linkStyle = LocalLinkStyle.current
    LazyColumn(
        size.scrollEdgeFade(list, top = 24.dp, bottom = 24.dp),
        state = list,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = com.iambishistha.omanote.ui.folders.LocalLiftedListEnd.current),
        // The card grid's rows sit twice as far apart as its columns, so a title reads as its own card's.
        verticalArrangement = Arrangement.spacedBy(if (linkStyle == "card") 24.dp else 12.dp),
    ) {
        if (items.size > 1) {
            item(key = "sort") {
                com.iambishistha.omanote.ui.components.ChromeSegmented(
                    items = listOf(
                        com.iambishistha.omanote.ui.components.ChromeSegment("new", "Newest"),
                        com.iambishistha.omanote.ui.components.ChromeSegment("old", "Oldest"),
                    ),
                    activeKey = if (newest) "new" else "old",
                    onChange = { model.newestFirst.value = it == "new" },
                    label = "Sort bookmarks",
                )
            }
        }
        if (items.isEmpty()) {
            item(key = "empty") { Text("No bookmarks in ${row.name} yet. Save a link into it, or move one here.", Modifier.padding(vertical = 12.dp), color = c.inkFaint, fontSize = 14.sp) }
        }
        // Cards sit two across; the Link and Compact styles are one list.
        if (linkStyle != "card") {
            items(items, key = { it.id }) { b -> BookmarkCard(b, categoryName = null, onEdit = onEditBookmark, onDelete = onDelete) }
        } else items(items.chunked(2), key = { pair -> pair.first().id }) { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (b in pair) androidx.compose.runtime.key(b.id) {
                    Box(Modifier.weight(1f)) { BookmarkCard(b, categoryName = null, onEdit = onEditBookmark, onDelete = onDelete, stacked = true) }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/** A Bookmarks category in the right panel: its bookmarks under a page's header. */
@Composable
fun BookmarkCategoryPanel(model: BookmarksModel, categoryKey: String, toasts: ToastQueue, onClose: () -> Unit) {
    val state by model.state.collectAsState()
    var editing by remember { mutableStateOf<Bookmark?>(null) }
    var edit by remember { mutableStateOf<CategoryEdit?>(null) }
    CategoryDialogs(model, edit, onDone = { edit = null }, onDeleted = onClose)
    val row = state.row(categoryKey) ?: return
    val onDelete = { b: Bookmark -> model.delete(b) { title, undo -> toasts.showDeleted("bookmark", title, undo) }; Unit }
    com.iambishistha.omanote.ui.folders.FolderPanel(row.name, row.category?.icon, row.category?.color, menuFor(model, row, { edit = it }, pin = false), onClose) { m ->
        CategoryContents(model, row, onEditBookmark = { editing = it }, onDelete = onDelete, size = m)
    }
    editing?.let { b ->
        BookmarkEditorSheet(
            b,
            state.categories,
            onSave = { url, categoryId -> model.save(b, url, categoryId); editing = null },
            onDelete = { onDelete(b); editing = null },
            onClose = { editing = null },
        )
    }
}

/** A Bookmarks category lifted over another screen (the canvas): its card, holding its bookmarks. */
@Composable
fun BookmarkCategoryLifted(model: BookmarksModel, categoryKey: String, toasts: ToastQueue, lifted: com.iambishistha.omanote.ui.folders.LiftedFolder) {
    val state by model.state.collectAsState()
    var editing by remember { mutableStateOf<Bookmark?>(null) }
    var edit by remember { mutableStateOf<CategoryEdit?>(null) }
    // Edit and delete without leaving the canvas; pinning is for the Bookmarks screen's own order.
    CategoryDialogs(model, edit, onDone = { edit = null }, onDeleted = { lifted.close() })
    val row = state.row(categoryKey) ?: return
    val onDelete = { b: Bookmark -> model.delete(b) { title, undo -> toasts.showDeleted("bookmark", title, undo) }; Unit }
    val slot = com.iambishistha.omanote.ui.folders.OpenFolderSlot(lifted.open, { m -> CategoryContents(model, row, onEditBookmark = { editing = it }, onDelete = onDelete, size = m) }, lifted.close, lifted.room, lifted.lift)
    androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.folders.LocalOpenFolder provides slot) {
        FolderGalleryCard(row.name, row.category?.icon, row.category?.color, menuFor(model, row, { edit = it }, pin = false), onOpen = {}) {}
    }
    editing?.let { b ->
        BookmarkEditorSheet(
            b,
            state.categories,
            onSave = { url, categoryId -> model.save(b, url, categoryId); editing = null },
            onDelete = { onDelete(b); editing = null },
            onClose = { editing = null },
        )
    }
}
