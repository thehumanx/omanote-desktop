package com.iambishistha.omanote.data.share

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import com.iambishistha.omanote.data.db.BaseDao
import com.iambishistha.omanote.domain.share.PageShare
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "shares", primaryKeys = ["id"], indices = [Index("pageId")])
data class PageShareEntity(@Embedded val row: PageShare)

/** What this device has done about a share, or still has to. Never synced or exported. */
@Entity(tableName = "share_local")
data class ShareLocalEntity(
    @PrimaryKey val id: String,
    /** Kept here too: a stop has to go through even if the share's own row has changed or gone. */
    val secret: String,
    /** Being made: nobody has the link yet. Found again after a restart, it's taken back. */
    val making: Boolean = false,
    /** Stop was pressed on this device and hasn't reached the server. */
    val stopping: Boolean = false,
    /** What this device last sent, or found was there already ([com.iambishistha.omanote.domain.share.ShareCrypto.print]). */
    val sentPrint: String? = null,
    val sentAt: Long? = null,
    /** When this device last asked the server about it. */
    val seenAt: Long = 0,
)

@Dao interface ShareDao : BaseDao<PageShareEntity> {
    @Query("SELECT * FROM shares WHERE id = :id") suspend fun get(id: String): PageShareEntity?
    @Query("SELECT * FROM shares") suspend fun all(): List<PageShareEntity>
    @Query("SELECT * FROM shares WHERE deletedAt IS NULL ORDER BY createdAt") fun observeLive(): Flow<List<PageShareEntity>>
    @Query("SELECT * FROM shares WHERE deletedAt IS NULL ORDER BY createdAt") suspend fun live(): List<PageShareEntity>
    @Query("SELECT * FROM shares WHERE deletedAt IS NOT NULL") fun observeTrash(): Flow<List<PageShareEntity>>
    @Query("SELECT id FROM shares WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>
    @Query("DELETE FROM shares WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int

    @Query("SELECT * FROM share_local") suspend fun locals(): List<ShareLocalEntity>
    @Query("SELECT * FROM share_local") fun observeLocals(): Flow<List<ShareLocalEntity>>
    @Query("SELECT * FROM share_local WHERE id = :id") suspend fun local(id: String): ShareLocalEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertLocalOrSkip(row: ShareLocalEntity): Long
    @Update suspend fun updateLocal(row: ShareLocalEntity)
    /** Skip-then-update, not @Upsert (see BaseDao). */
    suspend fun setLocal(row: ShareLocalEntity) { if (insertLocalOrSkip(row) == -1L) updateLocal(row) }
    @Query("DELETE FROM share_local WHERE id = :id") suspend fun forgetLocal(id: String)
}
