package com.iambishistha.omanote.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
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

/**
 * One table per record type. Each row embeds the domain model, so columns are exactly the
 * export's field names and the domain package stays free of Android imports.
 */
// Indexes for the lookups the app makes per write or per row: a folder's todos, a page's todos,
// and a repeating todo's done copy for one day.
@Entity(
    tableName = "todos",
    primaryKeys = ["id"],
    indices = [androidx.room.Index("folderId"), androidx.room.Index("pageId"), androidx.room.Index("recurringSourceId", "dueDateKey")],
)
data class TodoEntity(@Embedded val row: Todo)

@Entity(tableName = "todo_folders", primaryKeys = ["id"])
data class TodoFolderEntity(@Embedded val row: TodoFolder)

@Entity(tableName = "notes", primaryKeys = ["id"], indices = [androidx.room.Index("folderId")])
data class NoteEntity(@Embedded val row: Note)

@Entity(tableName = "note_folders", primaryKeys = ["id"])
data class NoteFolderEntity(@Embedded val row: NoteFolder)

@Entity(tableName = "pages", primaryKeys = ["id"])
data class PageEntity(@Embedded val row: Page)

@Entity(tableName = "bookmark_categories", primaryKeys = ["id"])
data class BookmarkCategoryEntity(@Embedded val row: BookmarkCategory)

// v4: pageId, for a page's links (BookmarkDao.byPage).
@Entity(tableName = "bookmarks", primaryKeys = ["id"], indices = [androidx.room.Index("pageId")])
data class BookmarkEntity(@Embedded val row: Bookmark)

@Entity(tableName = "events", primaryKeys = ["id"])
data class EventEntity(@Embedded val row: EventEntry)

@Entity(tableName = "files", primaryKeys = ["id"], indices = [androidx.room.Index("sendId")])
data class FileEntity(@Embedded val row: SentFile)

@Entity(tableName = "history", primaryKeys = ["id"])
data class HistoryEntity(@Embedded val row: HistoryItem)

/** Derived from content on every write; never edited directly. `name` is lowercase. */
@Entity(tableName = "hashtags", primaryKeys = ["artifactType", "artifactId", "name"])
data class HashtagEntity(val name: String, val display: String, val artifactType: String, val artifactId: String)

/** A page image on disk. `key` is the page's objectKey. */
@Entity(tableName = "images", primaryKeys = ["key"])
data class ImageEntity(val key: String, val file: String, val mimeType: String, val bytes: Long, val createdAt: Long)

/** Full-text index over live artifacts, rebuilt with each write. */
@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "search")
data class SearchEntity(val artifactType: String, val artifactId: String, val title: String, val body: String)

/** A fetched link preview, by URL (the web's Dexie linkPreviews table). A cache: never synced, never edited. */
@Entity(tableName = "link_previews")
data class LinkPreviewEntity(
    @androidx.room.PrimaryKey val url: String,
    val title: String,
    val siteName: String?,
    val description: String?,
    val thumbnailUrl: String?,
    val faviconUrl: String?,
    val fetchedAt: Long,
)
