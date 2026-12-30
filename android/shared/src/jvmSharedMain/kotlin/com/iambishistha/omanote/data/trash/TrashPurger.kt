package com.iambishistha.omanote.data.trash

import com.iambishistha.omanote.data.sync.DeviceClock
import com.iambishistha.omanote.data.sync.Erased
import com.iambishistha.omanote.data.sync.TombstoneEntity

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.collectImageKeys

data class PurgeReport(val rows: Int, val images: Int)

/**
 * Empties the trash: rows deleted more than [TRASH_DAYS] days ago go for good, with their hashtag and
 * search rows. Then any image no remaining page references is deleted. A page still in the
 * trash keeps its images, so restoring it brings them back.
 */
class TrashPurger(private val db: OmanoteDb, private val images: ImageStore, private val clock: Clock) {
    private val sync = DeviceClock(db)

    suspend fun purge(): PurgeReport = sweep(clock.now() - TRASH_DAYS * 86_400_000L)

    /** Trash → Empty trash: everything deleted goes for good now. */
    suspend fun empty(): PurgeReport = sweep(Long.MAX_VALUE)

    /**
     * Trash → Delete forever: one entry goes for good now, with what belongs to it (a page's todos
     * and links, a folder's items deleted with it), their hashtag and search rows, and any image
     * no page uses any more.
     */
    suspend fun erase(kind: TrashKind, id: String): PurgeReport {
        val rows = db.transaction {
            val ids = linkedMapOf(kind to mutableListOf(id))
            fun add(k: TrashKind, more: List<String>) { if (more.isNotEmpty()) ids.getOrPut(k) { mutableListOf() } += more }
            when (kind) {
                // A done todo's completion event goes with it.
                TrashKind.TODO -> db.events().bySourceTodo(id)?.row?.takeIf { it.deletedAt != null }?.let { add(TrashKind.EVENT, listOf(it.id)) }
                TrashKind.PAGE -> {
                    add(TrashKind.TODO, db.todos().byPage(id).map { it.row }.filter { it.deletedAt != null }.map { it.id })
                    add(TrashKind.BOOKMARK, db.bookmarks().byPage(id).map { it.row }.filter { it.deletedAt != null }.map { it.id })
                }
                TrashKind.TODO_FOLDER -> {
                    val at = db.todoFolders().get(id)?.row?.deletedAt
                    add(TrashKind.TODO, db.todos().byFolder(id).map { it.row }.filter { deletedTogether(it.deletedAt, at) }.map { it.id })
                }
                TrashKind.NOTE_FOLDER -> {
                    val at = db.noteFolders().get(id)?.row?.deletedAt
                    add(TrashKind.NOTE, db.notes().byFolder(id).map { it.row }.filter { deletedTogether(it.deletedAt, at) }.map { it.id })
                }
                TrashKind.BOOKMARK_CATEGORY -> {
                    val at = db.bookmarkCategories().get(id)?.row?.deletedAt
                    add(TrashKind.BOOKMARK, db.bookmarks().byCategory(id).map { it.row }.filter { deletedTogether(it.deletedAt, at) }.map { it.id })
                }
                else -> Unit
            }
            var n = 0
            for ((k, list) in ids) leaveTombstones(k.syncKind, list)
            ids.values.flatten().chunked(500).forEach { db.history().deleteFor(it) }
            for ((k, list) in ids) {
                k.indexType?.let { type -> list.forEach { db.index().deleteHashtags(type, it); db.index().deleteSearch(type, it) } }
                // In chunks: older Android's SQLite takes at most 999 values in one query.
                for (chunk in list.chunked(500)) n += when (k) {
                    TrashKind.TODO -> db.todos().erase(chunk)
                    TrashKind.NOTE -> db.notes().erase(chunk)
                    TrashKind.BOOKMARK -> db.bookmarks().erase(chunk)
                    TrashKind.EVENT -> db.events().erase(chunk)
                    TrashKind.PAGE -> db.pages().erase(chunk)
                    TrashKind.FILE -> { forgetFiles(chunk); db.files().erase(chunk) }
                    TrashKind.TODO_FOLDER -> db.todoFolders().erase(chunk)
                    TrashKind.NOTE_FOLDER -> db.noteFolders().erase(chunk)
                    TrashKind.BOOKMARK_CATEGORY -> db.bookmarkCategories().erase(chunk)
                }
            }
            n
        }
        return PurgeReport(rows, sweepImages())
    }

    /** Records the ids as erased for good, here and for paired devices, and drops their sync state. Call inside the purge's transaction. */
    private suspend fun leaveTombstones(kind: String, ids: List<String>) {
        if (ids.isEmpty()) return
        val now = clock.now()
        for (chunk in ids.chunked(500)) {
            Erased.leave(db, sync, kind, chunk)
            db.sync().addTombstones(chunk.map { TombstoneEntity(kind, it, now) })
            db.sync().deleteRows(kind, chunk)
        }
    }

    /** Where erased cards' files are, and how far they got, go with them. The files stay. */
    private suspend fun forgetFiles(ids: List<String>) = ids.chunked(500).forEach { db.files().deletePlaces(it); db.files().deleteTransfers(it) }

    private suspend fun sweep(before: Long): PurgeReport {
        val rows = db.transaction {
            val index = db.index()
            suspend fun dropIndex(type: String, ids: List<String>) = ids.forEach { index.deleteHashtags(type, it); index.deleteSearch(type, it) }
            val gone = listOf("todo" to db.todos().purgeable(before), "note" to db.notes().purgeable(before), "page" to db.pages().purgeable(before),
                "bookmark" to db.bookmarks().purgeable(before), "event" to db.events().purgeable(before), "file" to db.files().purgeable(before))
            for ((type, ids) in gone) dropIndex(type, ids)
            // A paired device mustn't bring these back: each leaves a tombstone (spec 2026-11-26-direct-sync §4).
            val kinds = mapOf("todo" to "todos", "note" to "notes", "page" to "pages", "bookmark" to "bookmarks", "event" to "events", "file" to "files")
            for ((type, ids) in gone) leaveTombstones(kinds.getValue(type), ids)
            forgetFiles(gone.last().second)
            // A link outlives its item by the Trash's 30 days, so emptying Trash early still removes the event from Google.
            val links = clock.now() - TRASH_DAYS * 86_400_000L
            leaveTombstones("calendar_links", db.calendar().purgeable(links))
            db.calendar().purge(links)
            leaveTombstones("shares", db.shares().purgeable(links))
            db.shares().purge(links)
            leaveTombstones("todo_folders", db.sync().purgeableTodoFolders(before))
            leaveTombstones("note_folders", db.sync().purgeableNoteFolders(before))
            leaveTombstones("bookmark_categories", db.sync().purgeableBookmarkCategories(before))
            db.sync().pruneTombstones(clock.now() - TOMBSTONE_DAYS * 86_400_000L)
            db.sync().pruneErased()
            // Their titles leave History too: "for good" means gone from the phone and from exports.
            gone.flatMap { it.second }.chunked(500).forEach { db.history().deleteFor(it) }
            db.todos().purge(before) + db.notes().purge(before) + db.pages().purge(before) + db.bookmarks().purge(before) +
                db.events().purge(before) + db.files().purge(before) + db.todoFolders().purge(before) + db.noteFolders().purge(before) + db.bookmarkCategories().purge(before)
        }
        return PurgeReport(rows, sweepImages())
    }

    /**
     * Deletes every image no remaining page (live or in the trash) references. Returns how many.
     * The images are listed before the pages are read, and a just-added one is left alone, so a
     * photo whose page hasn't saved yet (the save is debounced) or an import landing mid-sweep
     * isn't taken.
     */
    private suspend fun sweepImages(): Int {
        val settled = clock.now() - IMAGE_GRACE_MS
        val candidates = db.images().all().filter { it.createdAt <= settled }.map { it.key }
        val referenced = db.transaction { collectImageKeys(db.pages().all().map { it.row.docJson }).toSet() }
        var removed = 0
        for (key in candidates) {
            if (key !in referenced) {
                images.delete(key)
                removed++
            }
        }
        return removed
    }

    companion object {
        /** How long deleted things stay in Trash (spec 2026-11-19-android-trash). */
        const val TRASH_DAYS = 30

        /** How long an erased record's id is remembered, so a paired device can't bring it back. */
        const val TOMBSTONE_DAYS = 180L

        /** How old an unreferenced image must be before the sweep takes it. */
        const val IMAGE_GRACE_MS = 10 * 60_000L
    }
}
