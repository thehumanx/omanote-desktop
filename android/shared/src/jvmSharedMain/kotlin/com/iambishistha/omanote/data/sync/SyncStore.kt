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
import kotlinx.coroutines.flow.first
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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

    private fun copyTitle(title: String?, device: String) = "${title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled"} (conflict from $device)"

    private val kinds: Map<String, Kind<*>> = listOf(
        Kind("todos", Todo.serializer(), repos.todos, { it.updatedAt }),
        Kind("todo_folders", TodoFolder.serializer(), repos.todoFolders, { it.updatedAt }),
        Kind("notes", Note.serializer(), repos.notes, { it.updatedAt }, content = { it.title to it.body },
            asCopy = { n, id, device -> n.copy(id = id, clientKey = null, title = copyTitle(n.title ?: n.body.lineSequence().firstOrNull(), device)) }),
        Kind("note_folders", NoteFolder.serializer(), repos.noteFolders, { it.updatedAt }),
        Kind("pages", Page.serializer(), repos.pages, { it.updatedAt }, content = { listOf(it.title, it.docJson, it.icon, it.color) },
            asCopy = { p, id, device -> p.copy(id = id, clientKey = null, title = copyTitle(p.title, device), pinned = false) }),
        Kind("bookmark_categories", BookmarkCategory.serializer(), repos.bookmarkCategories, { it.updatedAt ?: 0 }),
        Kind("bookmarks", Bookmark.serializer(), repos.bookmarks, { it.updatedAt ?: 0 }),
        Kind("events", EventEntry.serializer(), repos.events, { it.updatedAt ?: 0 }),
        Kind("files", SentFile.serializer(), repos.files, { it.updatedAt }),
        Kind("calendar_links", com.iambishistha.omanote.domain.CalendarLink.serializer(), repos.calendarLinks, { it.updatedAt }),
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
            val row = kinds[s.kind]?.let { k -> encodeRow(k, s) }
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
        k.get(s.id)?.let { SyncRow(k.name, k.encode(it), s.changedBy, decodeVector(s.vector)) }

    /** Applies a peer's batch in one transaction, then re-plans reminders for the todos it touched. */
    suspend fun apply(batch: ChangeBatch, fromPeer: String, peerName: String, force: Boolean = false): ApplyReport {
        val todos = mutableSetOf<String>()
        var written = 0
        var copies = 0
        var ignored = 0
        db.transaction {
            val self = repos.sync.deviceId()
            val selfName = repos.sync.deviceName()
            for (row in batch.rows) {
                val kind = kinds[row.kind] ?: continue
                when (applyRow(kind, row, self, selfName, peerName, force)) {
                    Applied.WRITTEN -> written++
                    Applied.WITH_COPY -> { written++; copies++ }
                    Applied.TOMBSTONED -> ignored++
                    Applied.KEPT -> Unit
                }
                if (row.kind == "todos") (row.json["id"] as? JsonPrimitive)?.content?.let(todos::add)
            }
            FolderMerge(db, repos).run()
        }
        if (todos.isNotEmpty()) onTodosChanged(todos)
        return ApplyReport(written, copies, ignored)
    }

    private enum class Applied { WRITTEN, WITH_COPY, TOMBSTONED, KEPT }

    private suspend fun <T : Any> applyRow(k: Kind<T>, row: SyncRow, self: String, selfName: String, peerName: String, force: Boolean): Applied {
        val incoming = k.decode(row.json)
        val id = (row.json["id"] as? JsonPrimitive)?.content ?: return Applied.KEPT
        if (db.sync().tombstone(k.name, id) != null) return Applied.TOMBSTONED
        val local = k.get(id)
        val localSync = db.sync().row(k.name, id)
        // History only grows: a row already here is the same row.
        if (k.name == "history" && local != null) return Applied.KEPT
        val localVector = decodeVector(localSync?.vector)
        val localVersion = local?.let { Version(k.updatedAt(it), localSync?.changedBy ?: self) }
        val incomingVersion = Version(k.updatedAt(incoming), row.changedBy)
        suspend fun take(vector: VersionVector) = k.write(incoming, SyncRowEntity(k.name, id, repos.sync.nextSeq(), row.changedBy, encodeVector(vector)))
        /** Keeps this device's content, now marked as having seen [vector] (sent on, so others learn it too). */
        suspend fun keep(vector: VersionVector) {
            if (vector != localVector) db.sync().upsertRow(SyncRowEntity(k.name, id, repos.sync.nextSeq(), localSync?.changedBy ?: self, encodeVector(vector)))
        }
        // A re-copy after a long time apart: the peer's copy wins as it is.
        if (force) {
            if (local != incoming) take(mergeVectors(localVector, row.vector)) else keep(mergeVectors(localVector, row.vector))
            return Applied.WRITTEN
        }
        val differs = k.content != null && local != null && k.content.invoke(local) != k.content.invoke(incoming)
        val result = merge(localVersion, localVector, incomingVersion, row.vector, differs, k.asCopy != null, id)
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
                    val copy = k.asCopy!!.invoke(loser, out.copyId, if (loserVersion.changedBy == self) selfName else peerName)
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
