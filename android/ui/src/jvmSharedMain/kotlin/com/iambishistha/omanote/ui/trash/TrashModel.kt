package com.iambishistha.omanote.ui.trash

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.event.EventActions
import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.data.page.PageActions
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.data.trash.TrashKind
import com.iambishistha.omanote.data.trash.TrashPurger
import com.iambishistha.omanote.data.trash.deletedTogether
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** One row in Trash. [withCount]: the items that come back with it (a page's todos and links, a folder's items). */
data class TrashEntry(val kind: TrashKind, val id: String, val title: String, val deletedAt: Long, val withCount: Int = 0)

/**
 * Trash (spec 2026-11-19-android-trash): everything deleted in the last 30 days, newest first.
 * A page's todos and links and a folder's items deleted with it aren't listed on their own: they
 * come back (or go) with their page or folder. Repeating todos' done copies aren't listed either.
 */
class TrashModel(
    private val db: OmanoteDb,
    private val repos: Repositories,
    private val todos: TodoActions,
    private val notes: NoteActions,
    private val bookmarks: BookmarkActions,
    private val events: EventActions,
    private val pages: PageActions,
    private val purger: TrashPurger,
    /** App-lived: a restore or erase keeps going after Trash closes. */
    val scope: CoroutineScope,
) {
    private data class Items(val todos: List<com.iambishistha.omanote.domain.Todo>, val notes: List<com.iambishistha.omanote.domain.Note>, val bookmarks: List<com.iambishistha.omanote.domain.Bookmark>, val events: List<com.iambishistha.omanote.domain.EventEntry>, val pages: List<com.iambishistha.omanote.domain.Page>)
    private data class Folders(val todo: List<com.iambishistha.omanote.domain.TodoFolder>, val note: List<com.iambishistha.omanote.domain.NoteFolder>, val bookmark: List<com.iambishistha.omanote.domain.BookmarkCategory>)

    /** Null until the first read. */
    val entries: StateFlow<List<TrashEntry>?> = combine(
        combine(repos.todos.observeTrash(), repos.notes.observeTrash(), repos.bookmarks.observeTrash(), repos.events.observeTrash(), repos.pages.observeTrash()) { t, n, b, e, p -> Items(t, n, b, e, p) },
        combine(repos.todoFolders.observeTrash(), repos.noteFolders.observeTrash(), repos.bookmarkCategories.observeTrash()) { t, n, b -> Folders(t, n, b) },
        repos.files.observeTrash(),
    ) { items, folders, files -> build(items, folders, files) }.stateIn(scope, SharingStarted.Eagerly, null)

    private fun build(i: Items, f: Folders, files: List<com.iambishistha.omanote.domain.SentFile>): List<TrashEntry> {
        val out = mutableListOf<TrashEntry>()
        // A card, however many files it held. Its id here is the send's.
        files.groupBy { it.sendId }.forEach { (send, them) -> out += TrashEntry(TrashKind.FILE, send, com.iambishistha.omanote.ui.files.sendTitle(them), them.maxOf { it.deletedAt ?: 0 }) }
        val todoFolderAt = f.todo.associate { it.id to it.deletedAt }
        val noteFolderAt = f.note.associate { it.id to it.deletedAt }
        val categoryAt = f.bookmark.associate { it.id to it.deletedAt }
        // Folders, each with the items deleted with it.
        f.todo.forEach { folder -> out += TrashEntry(TrashKind.TODO_FOLDER, folder.id, folder.name, folder.deletedAt ?: 0, i.todos.count { it.folderId == folder.id && deletedTogether(it.deletedAt, folder.deletedAt) }) }
        f.note.forEach { folder -> out += TrashEntry(TrashKind.NOTE_FOLDER, folder.id, folder.name, folder.deletedAt ?: 0, i.notes.count { it.folderId == folder.id && deletedTogether(it.deletedAt, folder.deletedAt) }) }
        f.bookmark.forEach { c -> out += TrashEntry(TrashKind.BOOKMARK_CATEGORY, c.id, c.name, c.deletedAt ?: 0, i.bookmarks.count { it.categoryId == c.id && deletedTogether(it.deletedAt, c.deletedAt) }) }
        // Pages, each with its todos and links.
        // A todo or link removed from a page earlier isn't counted: it doesn't come back with it.
        i.pages.forEach { p -> out += TrashEntry(TrashKind.PAGE, p.id, p.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled page", p.deletedAt ?: 0, i.todos.count { it.pageId == p.id && deletedTogether(it.deletedAt, p.deletedAt) } + i.bookmarks.count { it.pageId == p.id && deletedTogether(it.deletedAt, p.deletedAt) }) }
        // Everything else on its own.
        i.todos.filter { it.pageId == null && it.recurringSourceId == null && !deletedTogether(it.deletedAt, it.folderId?.let(todoFolderAt::get)) }
            .forEach { out += TrashEntry(TrashKind.TODO, it.id, it.title.ifBlank { UNTITLED }, it.deletedAt ?: 0) }
        i.notes.filter { !deletedTogether(it.deletedAt, it.folderId?.let(noteFolderAt::get)) }
            .forEach { n -> out += TrashEntry(TrashKind.NOTE, n.id, n.title?.trim()?.takeIf { it.isNotEmpty() } ?: n.body.lineSequence().map { it.trim().trimStart('#', '-', '*', '>', ' ') }.firstOrNull { it.isNotEmpty() } ?: UNTITLED, n.deletedAt ?: 0) }
        i.bookmarks.filter { it.pageId == null && !deletedTogether(it.deletedAt, categoryAt[it.categoryId]) }
            .forEach { b -> out += TrashEntry(TrashKind.BOOKMARK, b.id, b.title.ifBlank { b.url }, b.deletedAt ?: 0) }
        // A done todo's completion event comes back (and goes) with its todo.
        i.events.filter { it.sourceType != "todo_completed" }.forEach { out += TrashEntry(TrashKind.EVENT, it.id, it.label.ifBlank { UNTITLED }, it.deletedAt ?: 0) }
        return out.sortedByDescending { it.deletedAt }
    }

    /** Puts [entry] back where it was; an item whose folder has since gone goes to Others / Uncategorized / Saved. */
    suspend fun restore(entry: TrashEntry) {
        when (entry.kind) {
            TrashKind.TODO -> {
                val todo = repos.todos.get(entry.id) ?: return
                val folderId = todo.folderId
                if (folderId != null && repos.todoFolders.get(folderId).let { it == null || it.deletedAt != null }) {
                    val others = todos.resolveFolder(null, TodoActions.DEFAULT_TODO_FOLDER_NAME)
                    repos.todos.upsert(todo.copy(folderId = others.id, folderName = others.name))
                }
                todos.restore(entry.id)
            }
            TrashKind.NOTE -> {
                val note = repos.notes.get(entry.id) ?: return
                val folderId = note.folderId
                if (folderId != null && repos.noteFolders.get(folderId).let { it == null || it.deletedAt != null }) repos.notes.upsert(note.copy(folderId = null, folderName = null))
                notes.restore(entry.id)
            }
            // A link whose category is gone shows under Saved by itself.
            TrashKind.BOOKMARK -> bookmarks.restore(entry.id)
            TrashKind.EVENT -> events.restore(entry.id)
            TrashKind.PAGE -> pages.restore(entry.id)
            TrashKind.FILE -> db.transaction { for (f in db.files().bySend(entry.id)) repos.files.restore(f.row.id) }
            TrashKind.TODO_FOLDER -> {
                val folder = repos.todoFolders.get(entry.id) ?: return
                val with = db.todos().byFolder(folder.id).map { it.row }.filter { deletedTogether(it.deletedAt, folder.deletedAt) }
                // A folder made since with the same name takes the todos instead of a second "Work".
                val same = db.todoFolders().all().map { it.row }.firstOrNull { it.deletedAt == null && it.name.equals(folder.name, ignoreCase = true) }
                db.transaction {
                    if (same == null) repos.todoFolders.restore(folder.id)
                    for (t in with) {
                        if (same != null) repos.todos.upsert(t.copy(folderId = same.id, folderName = same.name))
                        todos.restore(t.id)
                    }
                }
                // Merged into the live folder: the old one has nothing left to bring back, here or on a paired device.
                if (same != null) erase(entry)
            }
            TrashKind.NOTE_FOLDER -> {
                val folder = repos.noteFolders.get(entry.id) ?: return
                val with = db.notes().byFolder(folder.id).map { it.row }.filter { deletedTogether(it.deletedAt, folder.deletedAt) }
                val same = db.noteFolders().all().map { it.row }.firstOrNull { it.deletedAt == null && it.name.equals(folder.name, ignoreCase = true) }
                db.transaction {
                    if (same == null) repos.noteFolders.restore(folder.id)
                    for (n in with) {
                        if (same != null) repos.notes.upsert(n.copy(folderId = same.id, folderName = same.name))
                        notes.restore(n.id)
                    }
                }
                // Merged into the live folder: the old one has nothing left to bring back, here or on a paired device.
                if (same != null) erase(entry)
            }
            TrashKind.BOOKMARK_CATEGORY -> {
                val category = repos.bookmarkCategories.get(entry.id) ?: return
                val with = db.bookmarks().byCategory(category.id).map { it.row }.filter { deletedTogether(it.deletedAt, category.deletedAt) }
                val same = db.bookmarkCategories().all().map { it.row }.firstOrNull { it.deletedAt == null && it.name.equals(category.name, ignoreCase = true) }
                db.transaction {
                    if (same == null) repos.bookmarkCategories.restore(category.id)
                    for (b in with) {
                        if (same != null) repos.bookmarks.upsert(b.copy(categoryId = same.id))
                        bookmarks.restore(b.id)
                    }
                }
                // Merged into the live folder: the old one has nothing left to bring back, here or on a paired device.
                if (same != null) erase(entry)
            }
        }
    }

    /** Delete forever: [entry] (with what belongs to it) goes now. */
    suspend fun erase(entry: TrashEntry) {
        if (entry.kind == TrashKind.FILE) for (f in db.files().bySend(entry.id).filter { it.row.deletedAt != null }) purger.erase(entry.kind, f.row.id)
        else purger.erase(entry.kind, entry.id)
    }

    /** Empty trash: everything in it goes now. */
    suspend fun empty() { purger.empty() }

    /** Opening Trash also clears what's past 30 days, so nothing reads "goes today" for days. */
    suspend fun purgeExpired() { purger.purge() }

    companion object {
        const val UNTITLED = "Untitled"
    }
}
