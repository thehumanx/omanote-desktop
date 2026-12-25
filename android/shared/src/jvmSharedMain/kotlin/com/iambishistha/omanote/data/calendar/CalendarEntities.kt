package com.iambishistha.omanote.data.calendar

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.Update
import com.iambishistha.omanote.data.db.BaseDao
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.SentShape
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

@Entity(tableName = "calendar_links", primaryKeys = ["id"], indices = [Index("itemId"), Index("eventId")])
data class CalendarLinkEntity(@Embedded val row: CalendarLink)

/** What an item looked like when this device connected: it isn't sent until it differs. This device only. */
@Entity(tableName = "calendar_baseline")
data class CalendarBaselineEntity(@PrimaryKey val itemId: String, val shape: SentShape)

/** This device's own calendar values: the account, the switches, Google's sync token. Never synced or exported. */
@Entity(tableName = "calendar_state")
data class CalendarStateEntity(@PrimaryKey val key: String, val value: String)

class CalendarConverters {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @TypeConverter fun shapeToJson(v: SentShape): String = json.encodeToString(SentShape.serializer(), v)

    @TypeConverter fun jsonToShape(v: String): SentShape = json.decodeFromString(SentShape.serializer(), v)
}

@Dao interface CalendarDao : BaseDao<CalendarLinkEntity> {
    @Query("SELECT * FROM calendar_links WHERE id = :id") suspend fun get(id: String): CalendarLinkEntity?
    @Query("SELECT * FROM calendar_links") suspend fun all(): List<CalendarLinkEntity>
    @Query("SELECT * FROM calendar_links WHERE deletedAt IS NULL") fun observeLive(): Flow<List<CalendarLinkEntity>>
    @Query("SELECT * FROM calendar_links WHERE deletedAt IS NOT NULL") fun observeTrash(): Flow<List<CalendarLinkEntity>>
    @Query("SELECT * FROM calendar_links WHERE itemId = :itemId") suspend fun byItem(itemId: String): List<CalendarLinkEntity>
    @Query("SELECT * FROM calendar_links WHERE account = :account AND eventId = :eventId LIMIT 1") suspend fun byEvent(account: String, eventId: String): CalendarLinkEntity?
    @Query("SELECT id FROM calendar_links WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>
    @Query("DELETE FROM calendar_links WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBaseline(rows: List<CalendarBaselineEntity>)
    @Query("SELECT * FROM calendar_baseline") suspend fun baseline(): List<CalendarBaselineEntity>
    @Query("DELETE FROM calendar_baseline") suspend fun clearBaseline()

    @Query("SELECT * FROM calendar_state") suspend fun state(): List<CalendarStateEntity>
    @Query("SELECT * FROM calendar_state") fun observeState(): Flow<List<CalendarStateEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertStateOrSkip(row: CalendarStateEntity): Long
    @Update suspend fun updateState(row: CalendarStateEntity)
    suspend fun setState(key: String, value: String) { val row = CalendarStateEntity(key, value); if (insertStateOrSkip(row) == -1L) updateState(row) }
    @Query("DELETE FROM calendar_state WHERE key = :key") suspend fun clearState(key: String)
    @Query("DELETE FROM calendar_state") suspend fun clearAllState()
}
