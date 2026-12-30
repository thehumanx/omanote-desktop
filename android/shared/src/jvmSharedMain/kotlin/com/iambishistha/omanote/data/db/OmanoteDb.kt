package com.iambishistha.omanote.data.db

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [
        TodoEntity::class, TodoFolderEntity::class, NoteEntity::class, NoteFolderEntity::class, PageEntity::class,
        BookmarkCategoryEntity::class, BookmarkEntity::class, EventEntity::class, HistoryEntity::class,
        HashtagEntity::class, ImageEntity::class, SearchEntity::class, LinkPreviewEntity::class,
        com.iambishistha.omanote.data.sync.SyncRowEntity::class, com.iambishistha.omanote.data.sync.PeerEntity::class,
        com.iambishistha.omanote.data.sync.TombstoneEntity::class, com.iambishistha.omanote.data.sync.SyncMetaEntity::class,
        FileEntity::class, com.iambishistha.omanote.data.transfer.FilePlaceEntity::class, com.iambishistha.omanote.data.transfer.FileTransferEntity::class,
        com.iambishistha.omanote.data.calendar.CalendarLinkEntity::class, com.iambishistha.omanote.data.calendar.CalendarBaselineEntity::class, com.iambishistha.omanote.data.calendar.CalendarStateEntity::class,
        com.iambishistha.omanote.data.share.PageShareEntity::class, com.iambishistha.omanote.data.share.ShareLocalEntity::class,
    ],
    version = 8,
    exportSchema = true,
    // 8: shared pages (shares, share_local).
    // 7: Google Calendar (calendar_links, calendar_baseline, calendar_state).
    // 6: sent files (files, file_places, file_transfers).
    // 5: direct sync (sync_rows, peers, tombstones, sync_meta).
    // 2: the link-preview cache. 3: indexes on todos (folder, page, a repeat's done copy) and notes (folder).
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6, spec = RereadPeers::class), AutoMigration(from = 6, to = 7, spec = RereadPeers::class), AutoMigration(from = 7, to = 8, spec = RereadPeers::class)],
)
@TypeConverters(Converters::class, com.iambishistha.omanote.data.calendar.CalendarConverters::class)
@ConstructedBy(OmanoteDbConstructor::class)
abstract class OmanoteDb : RoomDatabase() {
    abstract fun todos(): TodoDao
    abstract fun todoFolders(): TodoFolderDao
    abstract fun notes(): NoteDao
    abstract fun noteFolders(): NoteFolderDao
    abstract fun pages(): PageDao
    abstract fun bookmarkCategories(): BookmarkCategoryDao
    abstract fun bookmarks(): BookmarkDao
    abstract fun events(): EventDao
    abstract fun history(): HistoryDao
    abstract fun index(): IndexDao
    abstract fun images(): ImageDao
    abstract fun linkPreviews(): LinkPreviewDao
    abstract fun files(): com.iambishistha.omanote.data.transfer.FileDao
    abstract fun calendar(): com.iambishistha.omanote.data.calendar.CalendarDao
    abstract fun shares(): com.iambishistha.omanote.data.share.ShareDao
    abstract fun sync(): com.iambishistha.omanote.data.sync.SyncDao
}

/**
 * An app that doesn't know a kind passes over its records, but still counts them as received. So the
 * update that learns about files, calendar links or shared pages asks each paired device for everything once more; what's already here is kept.
 */
class RereadPeers : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) = connection.execSQL("UPDATE peers SET lastSeqFromPeer = 0")
}

/** Room fills this in for each platform (Android and desktop). */
@Suppress("NO_ACTUAL_FOR_EXPECT", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object OmanoteDbConstructor : RoomDatabaseConstructor<OmanoteDb> {
    override fun initialize(): OmanoteDb
}
