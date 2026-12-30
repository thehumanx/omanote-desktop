package com.iambishistha.omanote.data.sync

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/*
 * What direct sync keeps (spec 2026-11-26-direct-sync-design). The synced records themselves are
 * untouched: each one's sync state is a row here, keyed by its kind and id, so the models and the
 * export stay as they were.
 */

/** The kinds that sync, by table name. */
val SYNCED_KINDS = listOf("todos", "todo_folders", "notes", "note_folders", "pages", "bookmark_categories", "bookmarks", "events", "files", "calendar_links", "shares", "history")

/**
 * A record's sync state: [changeSeq] is this device's counter when the record last changed here
 * (what a peer asks for), [changedBy] the device whose edit the content is ([DeviceClock.author]), and [vector] how far
 * the record has seen each device's edits (device id → that device's change number, as JSON),
 * which tells "newer than mine" from "changed at the same time" with any number of devices.
 */
@Entity(tableName = "sync_rows", primaryKeys = ["kind", "id"], indices = [Index("changeSeq")])
data class SyncRowEntity(
    val kind: String,
    val id: String,
    val changeSeq: Long,
    val changedBy: String,
    val vector: String = "{}",
)

/** A device paired with this one: its certificate (pinned) and how far its changes have reached us. */
@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val deviceId: String,
    val name: String,
    val certSha256: String,
    val certDer: ByteArray,
    val lastSeqFromPeer: Long = 0,
    /** How far the peer has confirmed receiving this device's changes: anything we changed later is "dirty" for it. */
    val lastSeqAckedByPeer: Long = 0,
    val lastSyncedAt: Long? = null,
    val pairedAt: Long,
) {
    override fun equals(other: Any?) = other is PeerEntity && other.deviceId == deviceId && other.certSha256 == certSha256 &&
        other.name == name && other.lastSeqFromPeer == lastSeqFromPeer && other.lastSeqAckedByPeer == lastSeqAckedByPeer && other.lastSyncedAt == lastSyncedAt && other.pairedAt == pairedAt
    override fun hashCode() = deviceId.hashCode()
}

/** A record erased from Trash for good: a peer sending it again is ignored (kept 180 days). */
@Entity(tableName = "tombstones", primaryKeys = ["kind", "id"])
data class TombstoneEntity(val kind: String, val id: String, val purgedAt: Long)

/** This device's own values: `deviceId`, `author`, `deviceName`, `seq`, and per peer `sent:<id>`. */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(@PrimaryKey val key: String, val value: String)

@Dao interface SyncDao {
    @Query("SELECT * FROM sync_rows WHERE kind = :kind AND id = :id") suspend fun row(kind: String, id: String): SyncRowEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertRowOrSkip(row: SyncRowEntity): Long
    @Update suspend fun updateRow(row: SyncRowEntity)
    /** Upserts skip-then-update, not @Upsert, and not @Transaction (see BaseDao). */
    suspend fun upsertRow(row: SyncRowEntity) { if (insertRowOrSkip(row) == -1L) updateRow(row) }
    @Query("SELECT * FROM sync_rows WHERE changeSeq > :after ORDER BY changeSeq LIMIT :limit") suspend fun rowsAfter(after: Long, limit: Int): List<SyncRowEntity>
    @Query("DELETE FROM sync_rows WHERE kind = :kind AND id IN (:ids)") suspend fun deleteRows(kind: String, ids: List<String>)

    @Query("SELECT id FROM todos WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'todos')") suspend fun unstampedTodos(): List<String>
    @Query("SELECT id FROM todo_folders WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'todo_folders')") suspend fun unstampedTodoFolders(): List<String>
    @Query("SELECT id FROM notes WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'notes')") suspend fun unstampedNotes(): List<String>
    @Query("SELECT id FROM note_folders WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'note_folders')") suspend fun unstampedNoteFolders(): List<String>
    @Query("SELECT id FROM pages WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'pages')") suspend fun unstampedPages(): List<String>
    @Query("SELECT id FROM bookmark_categories WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'bookmark_categories')") suspend fun unstampedBookmarkCategories(): List<String>
    @Query("SELECT id FROM bookmarks WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'bookmarks')") suspend fun unstampedBookmarks(): List<String>
    @Query("SELECT id FROM events WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'events')") suspend fun unstampedEvents(): List<String>
    @Query("SELECT id FROM files WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'files')") suspend fun unstampedFiles(): List<String>
    @Query("SELECT id FROM calendar_links WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'calendar_links')") suspend fun unstampedCalendarLinks(): List<String>
    @Query("SELECT id FROM shares WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'shares')") suspend fun unstampedShares(): List<String>
    @Query("SELECT id FROM history WHERE id NOT IN (SELECT id FROM sync_rows WHERE kind = 'history')") suspend fun unstampedHistory(): List<String>

    @Query("SELECT id FROM todo_folders WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeableTodoFolders(before: Long): List<String>
    @Query("SELECT id FROM note_folders WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeableNoteFolders(before: Long): List<String>
    @Query("SELECT id FROM bookmark_categories WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeableBookmarkCategories(before: Long): List<String>

    @Query("SELECT * FROM peers ORDER BY pairedAt") fun observePeers(): Flow<List<PeerEntity>>
    @Query("SELECT * FROM peers ORDER BY pairedAt") suspend fun peers(): List<PeerEntity>
    @Query("SELECT * FROM peers WHERE deviceId = :id") suspend fun peer(id: String): PeerEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertPeerOrSkip(peer: PeerEntity): Long
    @Update suspend fun updatePeer(peer: PeerEntity)
    suspend fun upsertPeer(peer: PeerEntity) { if (insertPeerOrSkip(peer) == -1L) updatePeer(peer) }
    @Query("UPDATE sync_rows SET changeSeq = changeSeq + :by") suspend fun raiseChangeSeqs(by: Long)
    // One column at a time, and only on a row that's there: a sync still running mustn't undo an unpairing.
    @Query("UPDATE peers SET lastSeqFromPeer = :seq WHERE deviceId = :id") suspend fun setSeqFromPeer(id: String, seq: Long)
    @Query("UPDATE peers SET lastSeqAckedByPeer = MAX(lastSeqAckedByPeer, :seq) WHERE deviceId = :id") suspend fun setSeqAckedByPeer(id: String, seq: Long)
    @Query("UPDATE peers SET lastSyncedAt = :at WHERE deviceId = :id") suspend fun setSyncedAt(id: String, at: Long)
    @Query("DELETE FROM peers WHERE deviceId = :id") suspend fun deletePeer(id: String)
    @Query("DELETE FROM peers") suspend fun deleteAllPeers()

    /** Deleted for good here, whatever kind it was: a History row says only the item's id. */
    @Query("SELECT EXISTS(SELECT 1 FROM tombstones WHERE id = :id)") suspend fun isGone(id: String): Boolean
    @Query("SELECT * FROM tombstones WHERE kind = :kind AND id = :id") suspend fun tombstone(kind: String, id: String): TombstoneEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTombstonesOrSkip(rows: List<TombstoneEntity>): List<Long>
    @Update suspend fun updateTombstone(row: TombstoneEntity)
    suspend fun addTombstones(rows: List<TombstoneEntity>) { insertTombstonesOrSkip(rows).forEachIndexed { i, id -> if (id == -1L) updateTombstone(rows[i]) } }
    @Query("DELETE FROM tombstones WHERE kind = :kind AND id = :id") suspend fun deleteTombstone(kind: String, id: String)
    @Query("DELETE FROM tombstones WHERE purgedAt < :before") suspend fun pruneTombstones(before: Long): Int
    /** [Erased] rows whose tombstone is gone. */
    @Query("DELETE FROM sync_rows WHERE kind = 'erased' AND id NOT IN (SELECT kind || '/' || id FROM tombstones)") suspend fun pruneErased()

    @Query("SELECT value FROM sync_meta WHERE key = :key") suspend fun meta(key: String): String?
    /** This device's change counter, as it moves: every local write raises it. */
    @Query("SELECT value FROM sync_meta WHERE key = 'seq'") fun observeSeq(): Flow<String?>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertMetaOrSkip(row: SyncMetaEntity): Long
    @Update suspend fun updateMeta(row: SyncMetaEntity)
    @Query("DELETE FROM sync_meta WHERE key = :key") suspend fun deleteMeta(key: String)
    suspend fun setMeta(row: SyncMetaEntity) { if (insertMetaOrSkip(row) == -1L) updateMeta(row) }
}
