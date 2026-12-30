package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.RecordRepository
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.collectImageKeys
import com.iambishistha.omanote.domain.isTooLong
import kotlinx.coroutines.flow.first
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** One record on the wire: its kind (table), the record as JSON, the device whose edit it is, and its version vector. */
@Serializable
data class SyncRow(val kind: String, val json: JsonObject, val changedBy: String, val vector: Map<String, Long> = emptyMap())

/** A page of changes: rows in change order, the last change number in it, and whether more follow. */
@Serializable
data class ChangeBatch(val rows: List<SyncRow>, val upToSeq: Long, val more: Boolean)

data class ApplyReport(val written: Int, val conflictCopies: Int, val ignoredTombstoned: Int)

/** About how much JSON one batch carries (well under [MAX_FRAME_BYTES]); a single larger record goes alone. */
const val MAX_BATCH_CHARS = 4_000_000

private val WireJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

/**
 * Lists this device's changes and applies a peer's (spec §2–§5). Records are read and written
 * through the repositories, so hashtags and search rebuild as for a local write.
 */
class SyncStore(
    private val db: OmanoteDb,
    private val repos: Repositories,
    /** Todos a batch changed, for reminders to be re-planned (after the batch commits). */
    private val onTodosChanged: suspend (Collection<String>) -> Unit,
) {
    /** How each synced kind is read, written and compared. */
    private inner class Kind<T : Any>(
        val name: String,
        val serializer: KSerializer<T>,
        val repo: RecordRepository<T>?,
        val updatedAt: (T) -> Long,
        /** Pages and notes: the parts a conflict is about (pin, hide and folder moves aren't). */
        val content: ((T) -> Any?)? = null,
        /** Pages and notes: the losing version as a new record with this id and a title saying where it came from. */
        val asCopy: ((T, String, String) -> T)? = null,
    ) {
        suspend fun get(id: String): T? = if (repo != null) repo.get(id) else db.history().get(id)?.row?.let { @Suppress("UNCHECKED_CAST") (it as T) }
        fun decode(json: JsonObject): T = WireJson.decodeFromJsonElement(serializer, json)
        fun encode(row: T): JsonObject = WireJson.encodeToJsonElement(serializer, row).jsonObject
        suspend fun write(row: T, sync: SyncRowEntity) {
            if (repo != null) repo.writeVerbatim(row, sync) else repos.history.writeVerbatim(row as HistoryItem, sync)
        }
    }

    private val kinds: Map<String, Kind<*>> = listOf(
        Kind("todos", Todo.serializer(), repos.todos, { it.updatedAt }),
        Kind("todo_folders", TodoFolder.serializer(), repos.todoFolders, { it.updatedAt }),
        Kind("notes", Note.serializer(), repos.notes, { it.updatedAt }, content = { it.title to it.body },
            asCopy = Note::asConflictCopy),
        Kind("note_folders", NoteFolder.serializer(), repos.noteFolders, { it.updatedAt }),
        Kind("pages", Page.serializer(), repos.pages, { it.updatedAt }, content = { listOf(it.title, it.docJson, it.icon, it.color) },
            asCopy = Page::asConflictCopy),
        Kind("bookmark_categories", BookmarkCategory.serializer(), repos.bookmarkCategories, { it.updatedAt ?: 0 }),
        Kind("bookmarks", Bookmark.serializer(), repos.bookmarks, { it.updatedAt ?: 0 }),
        Kind("events", EventEntry.serializer(), repos.events, { it.updatedAt ?: 0 }),
        Kind("files", SentFile.serializer(), repos.files, { it.updatedAt }),
        Kind("calendar_links", com.iambishistha.omanote.domain.CalendarLink.serializer(), repos.calendarLinks, { it.updatedAt }),
        Kind("shares", com.iambishistha.omanote.domain.share.PageShare.serializer(), repos.shares, { it.updatedAt }),
        Kind("history", HistoryItem.serializer(), null, { it.timestamp }),
    ).associateBy { it.name }

    /**
     * This device's changes after [seq], oldest first: up to [limit] rows and about [MAX_BATCH_CHARS]
     * of JSON, so a batch always fits in one frame. [ChangeBatch.upToSeq] is the last change it
     * covers (never more: a write landing meanwhile goes in the next batch).
     */
    suspend fun changesSince(seq: Long, limit: Int = 500): ChangeBatch {
        val syncRows = db.sync().rowsAfter(seq, limit)
        val rows = mutableListOf<SyncRow>()
        var chars = 0
        var upTo = seq
        var cut = false
        for (s in syncRows) {
            val row = if (s.kind == Erased.KIND) encodeErased(s) else kinds[s.kind]?.let { k -> encodeRow(k, s) }
            if (row != null) {
                val size = row.json.toString().length
                if (rows.isNotEmpty() && chars + size > MAX_BATCH_CHARS) { cut = true; break }
                rows += row
                chars += size
            }
            upTo = s.changeSeq
        }
        return ChangeBatch(rows, upTo, more = cut || syncRows.size == limit)
    }

    private suspend fun <T : Any> encodeRow(k: Kind<T>, s: SyncRowEntity): SyncRow? =
        k.get(s.id)?.takeUnless { isTooLong(it) }?.let { SyncRow(k.name, k.encode(it), s.changedBy, decodeVector(s.vector)) }

    /** Not sent for a record that's here again (a backup brought it back). */
    private suspend fun encodeErased(s: SyncRowEntity): SyncRow? {
        val (kind, id) = Erased.parse(s.id) ?: return null
        return if (kinds.getValue(kind).get(id) == null) Erased.toWire(s) else null
    }

    /**
     * The peer emptied a record from its Trash. Here it goes to Trash, unless it was edited since:
     * then it stays, and is sent again so it comes back there. Returns the record if it went to Trash.
     */
    private suspend fun applyErased(row: SyncRow): Pair<String, String>? {
        val named = (row.json["id"] as? JsonPrimitive)?.content?.let(Erased::parse) ?: return null
        val (kind, id) = named
        return if (trash(kinds.getValue(kind), id, row.vector)) named else null
    }

    private suspend fun <T : Any> trash(k: Kind<T>, id: String, erasedAt: VersionVector): Boolean {
        val local = k.get(id) ?: return false
        if ((k.encode(local)["deletedAt"] ?: JsonNull) !is JsonNull) return false
        val sync = db.sync().row(k.name, id) ?: return false
        if (!dominates(erasedAt, decodeVector(sync.vector))) {
            db.sync().upsertRow(sync.copy(changeSeq = repos.sync.nextSeq()))
            return false
        }
        k.repo!!.softDelete(id)
        return true
    }

    /** [force]: the peer's copy wins as it is, over anything here not edited after [forceUntil]. Applies a peer's batch in one transaction, then re-plans reminders for the todos it touched. */
    suspend fun apply(batch: ChangeBatch, fromPeer: String, peerName: String, force: Boolean = false, forceUntil: Long = Long.MAX_VALUE): ApplyReport {
        val todos = mutableSetOf<String>()
        var written = 0
        var copies = 0
        var ignored = 0
        var forgotten = 0L
        db.transaction {
            val self = repos.sync.author()
            val selfName = repos.sync.deviceName()
            for (row in batch.rows) {
                if (row.kind == Erased.KIND) {
                    applyErased(row)?.let { (kind, id) -> written++; if (kind == "todos") todos += id }
                    continue
                }
                val kind = kinds[row.kind] ?: continue
                // A change made here that this database knows nothing of: it was put back from an older copy.
                val fromHere = row.vector[self] ?: 0L
                if (fromHere > 0 && row.kind != "history") (row.json["id"] as? JsonPrimitive)?.content?.let { id ->
                    if (fromHere > (decodeVector(db.sync().row(row.kind, id)?.vector)[self] ?: 0L) && db.sync().tombstone(row.kind, id) == null) forgotten = maxOf(forgotten, fromHere)
                }
                when (applyRow(kind, row, self, selfName, peerName, force, forceUntil)) {
                    Applied.WRITTEN -> written++
                    Applied.WITH_COPY -> { written++; copies++ }
                    Applied.TOMBSTONED -> ignored++
                    Applied.KEPT -> Unit
                }
                if (row.kind == "todos") (row.json["id"] as? JsonPrimitive)?.content?.let(todos::add)
            }
            FolderMerge(db, repos).run()
            if (forgotten > 0) repos.sync.startOver(forgotten)
        }
        if (todos.isNotEmpty()) onTodosChanged(todos)
        return ApplyReport(written, copies, ignored)
    }

    private enum class Applied { WRITTEN, WITH_COPY, TOMBSTONED, KEPT }

    private suspend fun <T : Any> applyRow(k: Kind<T>, row: SyncRow, self: String, selfName: String, peerName: String, force: Boolean, forceUntil: Long): Applied {
        // One record this app can't read mustn't stop all the others.
        val incoming = try { k.decode(row.json) } catch (_: IllegalArgumentException) { return Applied.KEPT }
        val id = (row.json["id"] as? JsonPrimitive)?.content ?: return Applied.KEPT
        // From an older desktop, which had no limit: an Android phone that stored it couldn't read it back.
        if (isTooLong(incoming)) return Applied.KEPT
        if (db.sync().tombstone(k.name, id) != null) {
            // Emptied from Trash here. An edit made there since brings it back; anything older stays gone.
            val erased = db.sync().row(Erased.KIND, Erased.rowId(k.name, id))
            val editedSince = erased != null && row.json["deletedAt"].let { it == null || it is JsonNull } && !dominates(decodeVector(erased.vector), row.vector)
            if (!editedSince) {
                // Seen, though: a backup that brings the record back is newer than this too.
                if (erased != null) db.sync().upsertRow(erased.copy(vector = encodeVector(mergeVectors(decodeVector(erased.vector), row.vector))))
                return Applied.TOMBSTONED
            }
            Erased.forget(db, repos.sync, k.name, id)
        }
        val local = k.get(id)
        val localSync = db.sync().row(k.name, id)
        // History only grows: a row already here is the same row.
        if (k.name == "history" && local != null) return Applied.KEPT
        // It carries the item's title, which left this device when the item was deleted for good.
        if (incoming is HistoryItem && db.sync().isGone(incoming.itemId)) return Applied.TOMBSTONED
        val localVector = decodeVector(localSync?.vector)
        val localVersion = local?.let { Version(k.updatedAt(it), localSync?.changedBy ?: self) }
        val incomingVersion = Version(k.updatedAt(incoming), row.changedBy)
        // The peer has seen later edits from this device than it has itself, or another one with the same
        // number: the database was put back from an older one, and its change numbers were used a second time.
        // A newer time alone says nothing: this device's clock may just be ahead of the peer's.
        val seenHere = row.vector[self] ?: 0L
        val knownHere = localVector[self] ?: 0L
        val usedTwice = seenHere > knownHere || seenHere > 0 && seenHere == knownHere && row.changedBy == self
        val apart = localVersion != null && usedTwice && dominates(row.vector, localVector) && localVersion.updatedAt > incomingVersion.updatedAt
        suspend fun take(vector: VersionVector) = k.write(incoming, SyncRowEntity(k.name, id, repos.sync.nextSeq(), row.changedBy, encodeVector(vector)))
        /** Keeps this device's content, now marked as having seen [vector] (sent on, so others learn it too). */
        suspend fun keep(vector: VersionVector) {
            if (vector == localVector && !apart) return
            val seq = repos.sync.nextSeq()
            db.sync().upsertRow(SyncRowEntity(k.name, id, seq, localSync?.changedBy ?: self, encodeVector(if (apart) vector + (self to seq) else vector)))
        }
        // A re-copy after a long time apart: the peer's copy wins as it is.
        if (force && (local == null || k.updatedAt(local) <= forceUntil)) {
            if (local != incoming) take(mergeVectors(localVector, row.vector)) else keep(mergeVectors(localVector, row.vector))
            return Applied.WRITTEN
        }
        val differs = k.content != null && local != null && k.content.invoke(local) != k.content.invoke(incoming)
        // One conflict copy, made on both devices, titled with what each calls the other: both keep the same title.
        if (differs && localVersion == incomingVersion && k.content!!.invoke(incoming).toString() < k.content.invoke(local!!).toString()) {
            take(mergeVectors(localVector, row.vector))
            return Applied.WRITTEN
        }
        val result = merge(localVersion, localVector, incomingVersion, row.vector, differs, k.asCopy != null, id, apart)
        return when (val out = result.outcome) {
            MergeOutcome.KeepLocal -> { keep(result.vector); Applied.KEPT }
            MergeOutcome.LocalWins -> { keep(result.vector); Applied.KEPT }
            MergeOutcome.TakeIncoming -> { take(result.vector); Applied.WRITTEN }
            is MergeOutcome.KeepBoth -> {
                val loser = if (out.takeIncoming) local!! else incoming
                val loserVersion = if (out.takeIncoming) localVersion!! else incomingVersion
                val loserVector = if (out.takeIncoming) localVector else row.vector
                if (out.takeIncoming) take(result.vector) else keep(result.vector)
                if (k.get(out.copyId) == null && db.sync().tombstone(k.name, out.copyId) == null) {
                    // Made the same way on both devices (same id, time, device and vector), so the two copies are one.
                    val copy = k.asCopy!!.invoke(loser, out.copyId, if (repos.sync.isMine(loserVersion.changedBy)) selfName else peerName)
                    k.write(copy, SyncRowEntity(k.name, out.copyId, repos.sync.nextSeq(), loserVersion.changedBy, encodeVector(loserVector)))
                }
                Applied.WITH_COPY
            }
        }
    }

    /** Images a live page here uses that this device doesn't have yet. */
    suspend fun missingImageKeys(): List<String> {
        val have = db.images().all().map { it.key }.toSet()
        return collectImageKeys(repos.pages.observeLive().first().map { it.docJson }).filter { it !in have }
    }
}
