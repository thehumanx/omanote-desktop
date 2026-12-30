package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import java.security.SecureRandom

/**
 * This device's identity and change counter (spec §2). Every local write calls [touch], which gives
 * the record the next change number and this device's id, and keeps the base it last received.
 */
class DeviceClock internal constructor(private val db: OmanoteDb) {
    @Volatile private var id: String? = null

    /**
     * A random 128-bit id, made the first time it's asked for and kept. It's only remembered in
     * memory after [ensureDeviceId] (outside any transaction): one made inside a write that rolls
     * back must not outlive it.
     */
    suspend fun deviceId(): String = id ?: db.transaction {
        db.sync().meta(KEY_ID) ?: ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            .also { db.sync().setMeta(SyncMetaEntity(KEY_ID, it)) }
    }

    /** Makes and saves the id if needed, then keeps it in memory. Call at start, outside any transaction. */
    suspend fun ensureDeviceId(): String = deviceId().also { id = it }

    /** A new id for this install (its database came from another one). Call outside any transaction. */
    suspend fun resetDeviceId(): String {
        val fresh = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        db.transaction {
            db.sync().setMeta(SyncMetaEntity(KEY_ID, fresh))
            db.sync().deleteMeta(KEY_AUTHOR)
        }
        id = fresh
        return fresh
    }

    /**
     * The name this device's edits are counted under in version vectors: its id, until its database is
     * put back from an older copy ([putBack]). To other devices it's one more device's name.
     */
    suspend fun author(): String = db.sync().meta(KEY_AUTHOR) ?: deviceId()

    /** Whether an edit counted under [author] was made here, before or after a copy was put back. */
    suspend fun isMine(author: String): Boolean = deviceId().let { author == it || author.startsWith("$it.") }

    /** The highest change number sent to [peerId], or null if none was noted yet (before this was kept). */
    suspend fun sentTo(peerId: String): Long? = db.sync().meta(sentKey(peerId))?.toLongOrNull()

    /** Call before sending: [peerId] may know of changes up to [seq] from here on. */
    suspend fun noteSent(peerId: String, seq: Long) = db.transaction {
        if ((sentTo(peerId) ?: -1L) < seq) db.sync().setMeta(SyncMetaEntity(sentKey(peerId), seq.toString()))
    }

    private fun sentKey(peerId: String) = "sent:$peerId"

    /** What other devices call this one ("Pixel 8", "Laptop"); set by the app from the platform. */
    suspend fun deviceName(): String = db.sync().meta(KEY_NAME) ?: "Another device"

    suspend fun setDeviceName(name: String) = db.sync().setMeta(SyncMetaEntity(KEY_NAME, name.trim().take(40)))

    /** The next change number. Call inside the write's transaction. */
    suspend fun nextSeq(): Long {
        val next = (db.sync().meta(KEY_SEQ)?.toLongOrNull() ?: 0L) + 1
        db.sync().setMeta(SyncMetaEntity(KEY_SEQ, next.toString()))
        return next
    }

    /**
     * The database was put back from an older copy, so change numbers up to at least [used] are already
     * known to a peer and it would never ask for what has them now: every change gets a new, higher number.
     */
    suspend fun startOver(used: Long) = db.transaction {
        val by = maxOf(used, currentSeq())
        val top = currentSeq() + by
        db.sync().raiseChangeSeqs(by)
        db.sync().setMeta(SyncMetaEntity(KEY_SEQ, top.toString()))
    }

    /**
     * A peer has our changes up to [used], and this database only ever sent it those up to [sent]: it was
     * put back from an older copy, and the numbers after [sent] may each stand for two different edits.
     * The edits here are counted under a new name from now on, those numbers' included, so the ones made
     * before and after count as made apart and neither is lost.
     */
    suspend fun putBack(sent: Long, used: Long) = db.transaction {
        val before = author()
        val fresh = "${deviceId()}.${ByteArray(4).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }}"
        startOver(used)
        for (row in db.sync().rowsAfter(0, Int.MAX_VALUE)) {
            val vector = decodeVector(row.vector)
            if ((vector[before] ?: 0L) <= sent) continue
            val known = if (sent > 0) vector + (before to sent) else vector - before
            db.sync().upsertRow(row.copy(vector = encodeVector(known + (fresh to row.changeSeq))))
        }
        db.sync().setMeta(SyncMetaEntity(KEY_AUTHOR, fresh))
    }

    /** The highest change number given out so far. */
    suspend fun currentSeq(): Long = db.sync().meta(KEY_SEQ)?.toLongOrNull() ?: 0L

    /** A local write to [kind]/[id]: this device's edit, now seen up to its new change number. Call inside the write's transaction. */
    suspend fun touch(kind: String, id: String) {
        val existing = db.sync().row(kind, id)
        val seq = nextSeq()
        val self = author()
        db.sync().upsertRow(SyncRowEntity(kind, id, seq, self, encodeVector(decodeVector(existing?.vector) + (self to seq))))
    }

    /** Gives every record written before sync existed (or outside a repository) a change number. */
    suspend fun backfill() = db.transaction {
        for (kind in SYNCED_KINDS) for (rowId in db.sync().unstamped(kind)) touch(kind, rowId)
    }

    private suspend fun SyncDao.unstamped(kind: String): List<String> = when (kind) {
        "todos" -> unstampedTodos()
        "todo_folders" -> unstampedTodoFolders()
        "notes" -> unstampedNotes()
        "note_folders" -> unstampedNoteFolders()
        "pages" -> unstampedPages()
        "bookmark_categories" -> unstampedBookmarkCategories()
        "bookmarks" -> unstampedBookmarks()
        "events" -> unstampedEvents()
        "files" -> unstampedFiles()
        "calendar_links" -> unstampedCalendarLinks()
        "shares" -> unstampedShares()
        "history" -> unstampedHistory()
        else -> error("Not a synced kind: $kind")
    }

    private companion object {
        const val KEY_ID = "deviceId"
        const val KEY_AUTHOR = "author"
        const val KEY_SEQ = "seq"
        const val KEY_NAME = "deviceName"
    }
}
