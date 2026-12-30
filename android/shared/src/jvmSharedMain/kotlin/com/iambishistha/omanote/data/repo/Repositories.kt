package com.iambishistha.omanote.data.repo

import com.iambishistha.omanote.data.sync.DeviceClock
import com.iambishistha.omanote.data.sync.SyncRowEntity

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.BookmarkCategoryEntity
import com.iambishistha.omanote.data.db.BookmarkEntity
import com.iambishistha.omanote.data.db.EventEntity
import com.iambishistha.omanote.data.db.FileEntity
import com.iambishistha.omanote.data.db.HistoryEntity
import com.iambishistha.omanote.data.db.NoteEntity
import com.iambishistha.omanote.data.db.NoteFolderEntity
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.PageEntity
import com.iambishistha.omanote.data.db.TodoEntity
import com.iambishistha.omanote.data.db.TodoFolderEntity
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * One repository per record type, all built from [RecordRepository]. Every write stamps
 * `updatedAt` (the future sync cursor), deletes are soft, and the hashtag and search rows
 * change in the same transaction as the record.
 */
class RecordRepository<T : Any> internal constructor(
    private val db: OmanoteDb,
    private val clock: Clock,
    /** The table name: the record's kind for sync. */
    val kind: String,
    private val sync: DeviceClock,
    private val live: () -> Flow<List<T>>,
    private val trash: () -> Flow<List<T>>,
    private val load: suspend (String) -> T?,
    private val save: suspend (T) -> Unit,
    private val idOf: (T) -> String,
    private val deletedAtOf: (T) -> Long?,
    /** (row, now, previous) -> row stamped for a write. */
    private val stamp: (T, Long, T?) -> T,
    private val withDeletedAt: (T, Long?) -> T,
    private val indexDoc: ((T) -> IndexDoc)?,
) {
    fun observeLive(): Flow<List<T>> = live()

    fun observeTrash(): Flow<List<T>> = trash()

    suspend fun get(id: String): T? = load(id)

    suspend fun upsert(row: T): T = db.transaction {
        val stamped = stamp(row, clock.now(), load(idOf(row)))
        write(stamped)
        stamped
    }

    /** [at]: one time for a folder or page and everything deleted with it, so Trash can tell they went together. */
    suspend fun softDelete(id: String, at: Long = clock.now()) {
        db.transaction { load(id)?.let { write(stamp(withDeletedAt(it, at), clock.now(), it)) } }
    }

    suspend fun restore(id: String) {
        db.transaction { load(id)?.let { write(stamp(withDeletedAt(it, null), clock.now(), it)) } }
    }

    /**
     * Writes rows exactly as given (an import keeps the export's timestamps). With [syncRow] (a change
     * received from a peer) that sync state is stored as is; otherwise it counts as a local write.
     * Call inside a transaction.
     */
    internal suspend fun writeVerbatim(row: T, syncRow: SyncRowEntity? = null) = write(row, syncRow)

    private suspend fun write(row: T, syncRow: SyncRowEntity? = null) {
        save(row)
        indexDoc?.let { reindex(db, it(row), deletedAtOf(row) == null) }
        if (syncRow != null) db.sync().upsertRow(syncRow) else sync.touch(kind, idOf(row))
    }
}

private fun created(createdAt: Long, now: Long) = if (createdAt == 0L) now else createdAt

class Repositories(private val db: OmanoteDb, clock: Clock) {
    /** This device's id and change counter, shared by every repository. */
    val sync = DeviceClock(db)

    val todos = RecordRepository(
        db, clock, "todos", sync,
        live = { db.todos().observeLive().map { l -> l.map { it.row } } },
        trash = { db.todos().observeTrash().map { l -> l.map { it.row } } },
        load = { db.todos().get(it)?.row },
        save = { db.todos().upsert(TodoEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = { IndexDoc("todo", it.id, it.title, it.notes ?: "", "${it.title} ${it.notes ?: ""}") },
    )

    val notes = RecordRepository(
        db, clock, "notes", sync,
        live = { db.notes().observeLive().map { l -> l.map { it.row } } },
        trash = { db.notes().observeTrash().map { l -> l.map { it.row } } },
        load = { db.notes().get(it)?.row },
        save = { db.notes().upsert(NoteEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = { IndexDoc("note", it.id, it.title ?: "", it.body, "${it.title ?: ""} ${it.body}") },
    )

    val pages = RecordRepository(
        db, clock, "pages", sync,
        live = { db.pages().observeLive().map { l -> l.map { it.row } } },
        trash = { db.pages().observeTrash().map { l -> l.map { it.row } } },
        load = { db.pages().get(it)?.row },
        save = { db.pages().upsert(PageEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, prev ->
            // Pin and hide aren't edits to the document, so they leave editedAt alone (as on the web).
            val contentChanged = prev == null || prev.docJson != r.docJson || prev.title != r.title || prev.icon != r.icon || prev.color != r.color
            r.copy(updatedAt = now, createdAt = created(r.createdAt, now), editedAt = if (contentChanged) now else prev?.editedAt ?: r.editedAt)
        },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = { IndexDoc("page", it.id, it.title ?: "", it.preview, "${it.title ?: ""} ${it.preview}") },
    )

    val bookmarks = RecordRepository(
        db, clock, "bookmarks", sync,
        live = { db.bookmarks().observeLive().map { l -> l.map { it.row } } },
        trash = { db.bookmarks().observeTrash().map { l -> l.map { it.row } } },
        load = { db.bookmarks().get(it)?.row },
        save = { db.bookmarks().upsert(BookmarkEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = { IndexDoc("bookmark", it.id, it.title, listOfNotNull(it.siteName, it.url, it.description).joinToString(" "), null) },
    )

    val events = RecordRepository(
        db, clock, "events", sync,
        live = { db.events().observeLive().map { l -> l.map { it.row } } },
        trash = { db.events().observeTrash().map { l -> l.map { it.row } } },
        load = { db.events().get(it)?.row },
        save = { db.events().upsert(EventEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = { IndexDoc("event", it.id, it.label, it.notes ?: "", "${it.label} ${it.notes ?: ""}") },
    )

    /** Sent files' cards. Where each file is stays out of here ([com.iambishistha.omanote.data.transfer.FileDao]). */
    val files = RecordRepository(
        db, clock, "files", sync,
        live = { db.files().observeLive().map { l -> l.map { it.row } } },
        trash = { db.files().observeTrash().map { l -> l.map { it.row } } },
        load = { db.files().get(it)?.row },
        save = { db.files().upsert(FileEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = { IndexDoc("file", it.id, it.name, "", null) },
    )

    /** Which item is which event in Google Calendar. */
    val calendarLinks = RecordRepository(
        db, clock, "calendar_links", sync,
        live = { db.calendar().observeLive().map { l -> l.map { it.row } } },
        trash = { db.calendar().observeTrash().map { l -> l.map { it.row } } },
        load = { db.calendar().get(it)?.row },
        save = { db.calendar().upsert(com.iambishistha.omanote.data.calendar.CalendarLinkEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = null,
    )

    /** The links that open a page in a browser. */
    val shares = RecordRepository(
        db, clock, "shares", sync,
        live = { db.shares().observeLive().map { l -> l.map { it.row } } },
        trash = { db.shares().observeTrash().map { l -> l.map { it.row } } },
        load = { db.shares().get(it)?.row },
        save = { db.shares().upsert(com.iambishistha.omanote.data.share.PageShareEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = null,
    )

    val todoFolders = RecordRepository(
        db, clock, "todo_folders", sync,
        live = { db.todoFolders().observeLive().map { l -> l.map { it.row } } },
        trash = { db.todoFolders().observeTrash().map { l -> l.map { it.row } } },
        load = { db.todoFolders().get(it)?.row },
        save = { db.todoFolders().upsert(TodoFolderEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = null,
    )

    val noteFolders = RecordRepository(
        db, clock, "note_folders", sync,
        live = { db.noteFolders().observeLive().map { l -> l.map { it.row } } },
        trash = { db.noteFolders().observeTrash().map { l -> l.map { it.row } } },
        load = { db.noteFolders().get(it)?.row },
        save = { db.noteFolders().upsert(NoteFolderEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = null,
    )

    val bookmarkCategories = RecordRepository(
        db, clock, "bookmark_categories", sync,
        live = { db.bookmarkCategories().observeLive().map { l -> l.map { it.row } } },
        trash = { db.bookmarkCategories().observeTrash().map { l -> l.map { it.row } } },
        load = { db.bookmarkCategories().get(it)?.row },
        save = { db.bookmarkCategories().upsert(BookmarkCategoryEntity(it)) },
        idOf = { it.id }, deletedAtOf = { it.deletedAt },
        stamp = { r, now, _ -> r.copy(updatedAt = now, createdAt = created(r.createdAt, now)) },
        withDeletedAt = { r, d -> r.copy(deletedAt = d) },
        indexDoc = null,
    )

    val history = HistoryRepository(db, sync)
    val search = SearchRepository(db)
}

class HistoryRepository internal constructor(private val db: OmanoteDb, private val sync: DeviceClock) {
    fun observe(): Flow<List<HistoryItem>> = db.history().observe().map { l -> l.map { it.row } }

    suspend fun add(item: HistoryItem) = db.transaction {
        db.history().upsert(HistoryEntity(item))
        sync.touch("history", item.id)
    }

    /** A history row received from a peer, with its sync state. Call inside a transaction. */
    internal suspend fun writeVerbatim(item: HistoryItem, syncRow: SyncRowEntity) {
        db.history().upsert(HistoryEntity(item))
        db.sync().upsertRow(syncRow)
    }
}

data class SearchHitRow(val artifactType: String, val artifactId: String, val title: String)

class SearchRepository internal constructor(private val db: OmanoteDb) {
    /**
     * Full-text search over live artifacts. The query is reduced to its letter and digit
     * runs, each turned into a lowercase prefix term, so FTS syntax in what someone typed
     * (quotes, *, -, AND, NEAR) is only ever searched for, never interpreted.
     */
    suspend fun search(query: String, limit: Int = 50): List<SearchHitRow> {
        val terms = Regex("[\\p{L}\\p{N}]+").findAll(query.lowercase()).map { "${it.value}*" }.toList()
        if (terms.isEmpty()) return emptyList()
        return db.index().search(terms.joinToString(" "), limit).map { SearchHitRow(it.artifactType, it.artifactId, it.title) }
    }
}
