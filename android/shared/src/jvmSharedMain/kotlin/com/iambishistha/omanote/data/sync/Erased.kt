package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * "This was emptied from Trash", sent to paired devices as a change of its own kind. It has to be
 * said: once the record is gone there's no row left to send, and a device that hadn't heard of the
 * deletion yet would keep it for good. The vector is the record's at the end, so a device can tell
 * whether its own copy was edited since. An app older than this skips a kind it doesn't know.
 */
internal object Erased {
    const val KIND = "erased"

    /** Records that can be erased and come back. Calendar links aren't: theirs is Google's to settle. */
    private val KINDS = setOf("todos", "todo_folders", "notes", "note_folders", "pages", "bookmark_categories", "bookmarks", "events", "files")

    fun rowId(kind: String, id: String) = "$kind/$id"

    /** Leaves the word for [ids], from the sync state they still have. Call before that's deleted, inside the purge's transaction. */
    suspend fun leave(db: OmanoteDb, sync: DeviceClock, kind: String, ids: List<String>) {
        if (kind !in KINDS) return
        for (id in ids) {
            val last = db.sync().row(kind, id) ?: continue
            db.sync().upsertRow(SyncRowEntity(KIND, rowId(kind, id), sync.nextSeq(), sync.author(), last.vector))
        }
    }

    /** The record is wanted again: nothing here turns it away, and it counts as newer than every copy that was erased. Inside a transaction. */
    suspend fun forget(db: OmanoteDb, sync: DeviceClock, kind: String, id: String) {
        val erased = db.sync().row(KIND, rowId(kind, id))
        db.sync().deleteTombstone(kind, id)
        db.sync().deleteRows(KIND, listOf(rowId(kind, id)))
        if (erased != null) db.sync().upsertRow(erased.copy(kind = kind, id = id, changeSeq = sync.nextSeq()))
    }

    fun toWire(row: SyncRowEntity) = SyncRow(KIND, JsonObject(mapOf("id" to JsonPrimitive(row.id))), row.changedBy, decodeVector(row.vector))

    /** The record [rowId] names, or null for one this app can't erase. */
    fun parse(rowId: String): Pair<String, String>? {
        val kind = rowId.substringBefore('/')
        val id = rowId.substringAfter('/', "")
        return if (kind in KINDS && id.isNotEmpty()) kind to id else null
    }
}
