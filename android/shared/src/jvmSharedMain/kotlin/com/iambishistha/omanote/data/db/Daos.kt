package com.iambishistha.omanote.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/*
 * Upserts are an insert that skips a row already there, then an update of it: never Room's @Upsert,
 * which tells a "row exists" error by its text, and the bundled SQLite on some machines garbles that
 * text (CI's Linux did), so the update never ran and the write failed.
 * Plain methods, not @Transaction: on Android a @Transaction method opens its own transaction on
 * another thread, which waits forever for the connection OmanoteDb.transaction already holds, so
 * every repository save hung. Writes that must be all-or-nothing run inside OmanoteDb.transaction.
 */
interface BaseDao<E> {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertOrSkip(row: E): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertOrSkipAll(rows: List<E>): List<Long>
    @Update suspend fun update(row: E)

    suspend fun upsert(row: E) { if (insertOrSkip(row) == -1L) update(row) }

    suspend fun upsertAll(rows: List<E>) {
        insertOrSkipAll(rows).forEachIndexed { i, id -> if (id == -1L) update(rows[i]) }
    }
}

@Dao interface TodoDao : BaseDao<TodoEntity> {
    @Query("SELECT * FROM todos WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeLive(): Flow<List<TodoEntity>>
    @Query("SELECT * FROM todos WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<TodoEntity>>
    @Query("SELECT * FROM todos WHERE id = :id") suspend fun get(id: String): TodoEntity?
    @Query("SELECT * FROM todos") suspend fun all(): List<TodoEntity>
    @Query("DELETE FROM todos WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM todos WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
    @Query("SELECT id FROM todos WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>
    @Query("SELECT * FROM todos WHERE folderId = :folderId") suspend fun byFolder(folderId: String): List<TodoEntity>
    @Query("SELECT * FROM todos WHERE pageId = :pageId") suspend fun byPage(pageId: String): List<TodoEntity>
    /** A series' completion row for one date, deleted or not (`findOccurrenceCompletion`). */
    @Query("SELECT * FROM todos WHERE recurringSourceId = :masterId AND dueDateKey = :dueDateKey LIMIT 1") suspend fun completionFor(masterId: String, dueDateKey: String): TodoEntity?
    @Query("SELECT * FROM todos WHERE deletedAt IS NULL AND status = 'open' AND dueDateKey IS NOT NULL AND dueTime IS NOT NULL") suspend fun openWithDueTime(): List<TodoEntity>
}

@Dao interface TodoFolderDao : BaseDao<TodoFolderEntity> {
    @Query("SELECT * FROM todo_folders WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeLive(): Flow<List<TodoFolderEntity>>
    @Query("SELECT * FROM todo_folders WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<TodoFolderEntity>>
    @Query("SELECT * FROM todo_folders WHERE id = :id") suspend fun get(id: String): TodoFolderEntity?
    @Query("SELECT * FROM todo_folders") suspend fun all(): List<TodoFolderEntity>
    @Query("DELETE FROM todo_folders WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM todo_folders WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
}

@Dao interface NoteDao : BaseDao<NoteEntity> {
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeLive(): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun get(id: String): NoteEntity?
    @Query("SELECT * FROM notes") suspend fun all(): List<NoteEntity>
    @Query("SELECT * FROM notes WHERE folderId = :folderId") suspend fun byFolder(folderId: String): List<NoteEntity>
    @Query("DELETE FROM notes WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM notes WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
    @Query("SELECT id FROM notes WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>
}

@Dao interface NoteFolderDao : BaseDao<NoteFolderEntity> {
    @Query("SELECT * FROM note_folders WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeLive(): Flow<List<NoteFolderEntity>>
    @Query("SELECT * FROM note_folders WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<NoteFolderEntity>>
    @Query("SELECT * FROM note_folders WHERE id = :id") suspend fun get(id: String): NoteFolderEntity?
    @Query("SELECT * FROM note_folders") suspend fun all(): List<NoteFolderEntity>
    @Query("DELETE FROM note_folders WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM note_folders WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
}

@Dao interface PageDao : BaseDao<PageEntity> {
    @Query("SELECT * FROM pages WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeLive(): Flow<List<PageEntity>>
    @Query("SELECT * FROM pages WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<PageEntity>>
    @Query("SELECT * FROM pages WHERE id = :id") suspend fun get(id: String): PageEntity?
    @Query("SELECT * FROM pages") suspend fun all(): List<PageEntity>
    @Query("SELECT * FROM pages WHERE deletedAt IS NULL") suspend fun live(): List<PageEntity>
    @Query("DELETE FROM pages WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM pages WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
    @Query("SELECT id FROM pages WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>
}

@Dao interface BookmarkCategoryDao : BaseDao<BookmarkCategoryEntity> {
    @Query("SELECT * FROM bookmark_categories WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeLive(): Flow<List<BookmarkCategoryEntity>>
    @Query("SELECT * FROM bookmark_categories WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<BookmarkCategoryEntity>>
    @Query("SELECT * FROM bookmark_categories WHERE id = :id") suspend fun get(id: String): BookmarkCategoryEntity?
    @Query("SELECT * FROM bookmark_categories") suspend fun all(): List<BookmarkCategoryEntity>
    @Query("DELETE FROM bookmark_categories WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM bookmark_categories WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
}

@Dao interface BookmarkDao : BaseDao<BookmarkEntity> {
    @Query("SELECT * FROM bookmarks WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeLive(): Flow<List<BookmarkEntity>>
    @Query("SELECT * FROM bookmarks WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<BookmarkEntity>>
    @Query("SELECT * FROM bookmarks WHERE id = :id") suspend fun get(id: String): BookmarkEntity?
    @Query("SELECT * FROM bookmarks") suspend fun all(): List<BookmarkEntity>
    @Query("SELECT * FROM bookmarks WHERE pageId = :pageId") suspend fun byPage(pageId: String): List<BookmarkEntity>
    @Query("SELECT * FROM bookmarks WHERE categoryId = :categoryId") suspend fun byCategory(categoryId: String): List<BookmarkEntity>
    @Query("DELETE FROM bookmarks WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM bookmarks WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
    @Query("SELECT id FROM bookmarks WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>
}

@Dao interface EventDao : BaseDao<EventEntity> {
    @Query("SELECT * FROM events WHERE deletedAt IS NULL ORDER BY loggedAt DESC") fun observeLive(): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<EventEntity>>
    @Query("SELECT * FROM events WHERE id = :id") suspend fun get(id: String): EventEntity?
    @Query("SELECT * FROM events") suspend fun all(): List<EventEntity>
    @Query("DELETE FROM events WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purge(before: Long): Int
    @Query("DELETE FROM events WHERE id IN (:ids) AND deletedAt IS NOT NULL") suspend fun erase(ids: List<String>): Int
    @Query("SELECT id FROM events WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeable(before: Long): List<String>
    /** The event a todo's completion derived, deleted or not (`getDerivedEventEntryForTodo`). */
    @Query("SELECT * FROM events WHERE sourceTodoId = :todoId LIMIT 1") suspend fun bySourceTodo(todoId: String): EventEntity?
}

@Dao interface HistoryDao : BaseDao<HistoryEntity> {
    @Query("SELECT * FROM history ORDER BY timestamp DESC") fun observe(): Flow<List<HistoryEntity>>
    @Query("SELECT * FROM history ORDER BY timestamp ASC") suspend fun all(): List<HistoryEntity>
    @Query("SELECT * FROM history WHERE id = :id") suspend fun get(id: String): HistoryEntity?
    /** Delete forever and the purge take an item's title out of History too. */
    @Query("DELETE FROM history WHERE itemId IN (:ids)") suspend fun deleteFor(ids: List<String>): Int
}

@Dao interface IndexDao {
    @Query("DELETE FROM hashtags WHERE artifactType = :type AND artifactId = :id") suspend fun deleteHashtags(type: String, id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertHashtags(rows: List<HashtagEntity>)
    @Query("SELECT * FROM hashtags WHERE artifactType = :type AND artifactId = :id") suspend fun hashtagsFor(type: String, id: String): List<HashtagEntity>
    @Query("SELECT * FROM hashtags") fun observeHashtags(): Flow<List<HashtagEntity>>
    @Query("DELETE FROM search WHERE artifactType = :type AND artifactId = :id") suspend fun deleteSearch(type: String, id: String)
    @Insert suspend fun insertSearch(row: SearchEntity)
    @Query("SELECT artifactType, artifactId, title, body FROM search WHERE search MATCH :match LIMIT :limit") suspend fun search(match: String, limit: Int): List<SearchEntity>
    @Query("SELECT COUNT(*) FROM search WHERE artifactType = :type AND artifactId = :id") suspend fun searchRows(type: String, id: String): Int
}

@Dao interface ImageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertOrSkip(row: ImageEntity): Long
    @Update suspend fun update(row: ImageEntity)
    suspend fun upsert(row: ImageEntity) { if (insertOrSkip(row) == -1L) update(row) }
    @Query("SELECT * FROM images WHERE `key` = :key") suspend fun get(key: String): ImageEntity?
    @Query("SELECT * FROM images") suspend fun all(): List<ImageEntity>
    @Query("DELETE FROM images WHERE `key` = :key") suspend fun delete(key: String)
}

@Dao interface LinkPreviewDao {
    @Query("SELECT * FROM link_previews WHERE url = :url") suspend fun get(url: String): LinkPreviewEntity?
    @Query("SELECT * FROM link_previews WHERE url = :url") fun observe(url: String): Flow<LinkPreviewEntity?>
    @androidx.room.Upsert suspend fun upsert(entity: LinkPreviewEntity)
}
