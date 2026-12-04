package com.iambishistha.omanote.data.db

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverters

@Database(
    entities = [
        TodoEntity::class, TodoFolderEntity::class, NoteEntity::class, NoteFolderEntity::class, PageEntity::class,
        BookmarkCategoryEntity::class, BookmarkEntity::class, EventEntity::class, HistoryEntity::class,
        HashtagEntity::class, ImageEntity::class, SearchEntity::class, LinkPreviewEntity::class,
        com.iambishistha.omanote.data.sync.SyncRowEntity::class, com.iambishistha.omanote.data.sync.PeerEntity::class,
        com.iambishistha.omanote.data.sync.TombstoneEntity::class, com.iambishistha.omanote.data.sync.SyncMetaEntity::class,
    ],
    version = 5,
    exportSchema = true,
    // 5: direct sync (sync_rows, peers, tombstones, sync_meta).
    // 2: the link-preview cache. 3: indexes on todos (folder, page, a repeat's done copy) and notes (folder).
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
@TypeConverters(Converters::class)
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
    abstract fun sync(): com.iambishistha.omanote.data.sync.SyncDao
}

/** Room fills this in for each platform (Android and desktop). */
@Suppress("NO_ACTUAL_FOR_EXPECT", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object OmanoteDbConstructor : RoomDatabaseConstructor<OmanoteDb> {
    override fun initialize(): OmanoteDb
}
