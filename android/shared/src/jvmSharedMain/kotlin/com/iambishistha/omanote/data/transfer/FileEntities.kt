package com.iambishistha.omanote.data.transfer

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import com.iambishistha.omanote.data.db.BaseDao
import com.iambishistha.omanote.data.db.FileEntity
import kotlinx.coroutines.flow.Flow

/*
 * What this device keeps about files for itself (spec 2026-12-24-file-sending-design). The card is a
 * synced record like any other; these two tables never leave the device.
 */

/** Where a file is on this device (a path, or a content address on Android), and what it was like when last seen. */
@Entity(tableName = "file_places")
data class FilePlaceEntity(@PrimaryKey val fileId: String, val location: String, val size: Long?, val modifiedAt: Long?)

/** How far a file has got with a device, and what stopped it ([FileProblem]). */
@Entity(tableName = "file_transfers", primaryKeys = ["fileId", "peerId"])
data class FileTransferEntity(
    val fileId: String,
    val peerId: String,
    val bytesDone: Long = 0,
    /** The original's modified time and size when its pieces were taken: different ones now mean start again. */
    val sourceModifiedAt: Long? = null,
    val sourceSize: Long? = null,
    val problem: String? = null,
)

/** [FileTransferEntity.problem]: what stopped a file. */
object FileProblem {
    const val MISSING = "missing"
    const val NO_ROOM = "noRoom"
    const val NO_FOLDER = "noFolder"
    /** Edited every time it was being sent, like a recording still being made. */
    const val CHANGING = "changing"
    /** The receiving device wouldn't save it. */
    const val REFUSED = "refused"
}

@Dao interface FileDao : BaseDao<FileEntity> {
    @Query("SELECT * FROM files WHERE deletedAt IS NULL ORDER BY createdAt DESC, id") fun observeLive(): Flow<List<FileEntity>>
    @Query("SELECT * FROM files WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<FileEntity>>
    @Query("SELECT * FROM files WHERE id = :id") suspend fun get(id: String): FileEntity?
    @Query("SELECT * FROM files") suspend fun all(): List<FileEntity>
    @Query("SELECT * FROM files WHERE sendId = :sendId ORDER BY createdAt, id") suspend fun bySend(sendId: String): List<FileEntity>
    /** Files still to arrive at a device, oldest first. */
    @Query("SELECT * FROM files WHERE toDevice = :deviceId AND state = 'open' AND deletedAt IS NULL ORDER BY createdAt, id") suspend fun openTo(deviceId: String): List<FileEntity>
    @Query("SELECT * FROM files WHERE fromDevice = :deviceId AND state = 'open' AND deletedAt IS NULL ORDER BY createdAt, id") suspend fun openFrom(deviceId: String): List<FileEntity>
    @Query("DELETE FROM files WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM files WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
    @Query("SELECT id FROM files WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>

    @Query("SELECT * FROM file_places WHERE fileId = :fileId") suspend fun place(fileId: String): FilePlaceEntity?
    @Query("SELECT * FROM file_places") fun observePlaces(): Flow<List<FilePlaceEntity>>
    @Query("SELECT * FROM file_places") suspend fun places(): List<FilePlaceEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertPlaceOrSkip(row: FilePlaceEntity): Long
    @Update suspend fun updatePlace(row: FilePlaceEntity)
    /** Upserts skip-then-update, not @Upsert (see BaseDao). */
    suspend fun upsertPlace(row: FilePlaceEntity) { if (insertPlaceOrSkip(row) == -1L) updatePlace(row) }
    /** [row] is what's at its location now: a card that had another file there has lost it. */
    suspend fun claimPlace(row: FilePlaceEntity) { deleteOthersAt(row.location, row.fileId); upsertPlace(row) }
    @Query("DELETE FROM file_places WHERE location = :location AND fileId != :fileId") suspend fun deleteOthersAt(location: String, fileId: String)
    @Query("DELETE FROM file_places WHERE fileId IN (:ids)") suspend fun deletePlaces(ids: List<String>)

    @Query("SELECT * FROM file_transfers WHERE fileId = :fileId AND peerId = :peerId") suspend fun transfer(fileId: String, peerId: String): FileTransferEntity?
    @Query("SELECT * FROM file_transfers WHERE fileId = :fileId") suspend fun transfersOf(fileId: String): List<FileTransferEntity>
    @Query("SELECT * FROM file_transfers WHERE peerId = :peerId") suspend fun transfersWith(peerId: String): List<FileTransferEntity>
    @Query("SELECT * FROM file_transfers") fun observeTransfers(): Flow<List<FileTransferEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTransferOrSkip(row: FileTransferEntity): Long
    @Update suspend fun updateTransfer(row: FileTransferEntity)
    suspend fun upsertTransfer(row: FileTransferEntity) { if (insertTransferOrSkip(row) == -1L) updateTransfer(row) }
    @Query("DELETE FROM file_transfers WHERE fileId IN (:ids)") suspend fun deleteTransfers(ids: List<String>)
}
