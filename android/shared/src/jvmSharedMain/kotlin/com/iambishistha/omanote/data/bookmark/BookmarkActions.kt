package com.iambishistha.omanote.data.bookmark

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.prettyHostname
import com.iambishistha.omanote.domain.randomId

data class NewBookmark(
    val url: String,
    val createdDateKey: String,
    val categoryId: String? = null,
    /** Find-or-create by name (the composer's category field, a page link's "Saved"). */
    val categoryName: String? = null,
    val clientKey: String? = null,
    val pageId: String? = null,
    /** Set for one made elsewhere (the browser's extension): its own id and time. */
    val id: String? = null,
    val createdAt: Long? = null,
)

data class BookmarkEdit(val url: String, val categoryId: String)

/** convex/bookmarks.ts's bookmark rules. A bookmark's title is its host until its preview lands. */
class BookmarkActions(private val db: OmanoteDb, private val repos: Repositories, private val clock: Clock) {
    suspend fun bookmark(id: String): Bookmark? = db.bookmarks().get(id)?.row

    suspend fun create(input: NewBookmark): Bookmark = db.transaction {
        val category = input.categoryId?.let { liveCategory(it) }
            ?: input.categoryName?.trim()?.takeIf { it.isNotEmpty() }?.let { findOrCreateCategory(it) }
            ?: firstOrInbox()
        val title = runCatching { prettyHostname(input.url) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: input.url
        val bookmark = repos.bookmarks.upsert(
            Bookmark(id = input.id ?: randomId(), createdAt = input.createdAt ?: 0, clientKey = input.clientKey, categoryId = category.id, url = input.url, title = title, createdDateKey = input.createdDateKey, pageId = input.pageId),
        )
        record(bookmark.id, "created", bookmark.title, null, restorable = false)
        bookmark
    }

    suspend fun update(id: String, edit: BookmarkEdit): Bookmark = db.transaction {
        val bookmark = bookmark(id)?.takeIf { it.deletedAt == null } ?: throw ActionError("Not found")
        liveCategory(edit.categoryId) ?: throw ActionError("Category not found")
        val saved = repos.bookmarks.upsert(bookmark.copy(url = edit.url, categoryId = edit.categoryId))
        record(id, "edited", saved.title, "Updated bookmark details", restorable = false)
        saved
    }

    /** The fetched preview fills the bookmark in. Not an edit: no history row. */
    suspend fun applyPreview(id: String, preview: LinkPreview) {
        db.transaction {
            val bookmark = bookmark(id)?.takeIf { it.deletedAt == null } ?: return@transaction
            repos.bookmarks.upsert(
                bookmark.copy(
                    title = preview.title.ifBlank { bookmark.title },
                    siteName = preview.siteName,
                    description = preview.description,
                    thumbnailUrl = preview.thumbnailUrl,
                    faviconUrl = preview.faviconUrl,
                ),
            )
        }
    }

    suspend fun delete(id: String) {
        db.transaction {
            val bookmark = bookmark(id)?.takeIf { it.deletedAt == null } ?: return@transaction
            softDelete(bookmark, clock.now())
        }
    }

    suspend fun restore(id: String) {
        db.transaction {
            val bookmark = bookmark(id)?.takeIf { it.deletedAt != null } ?: return@transaction
            repos.bookmarks.restore(id)
            record(id, "edited", bookmark.title, "Restored bookmark", restorable = false)
        }
    }

    /** For BookmarkCategoryActions.deleteWithBookmarks. Call inside a transaction. */
    internal suspend fun softDelete(bookmark: Bookmark, at: Long) {
        repos.bookmarks.softDelete(bookmark.id, at)
        record(bookmark.id, "deleted", bookmark.title, null, restorable = true)
    }

    private suspend fun liveCategory(id: String): BookmarkCategory? = db.bookmarkCategories().get(id)?.row?.takeIf { it.deletedAt == null }

    private suspend fun findOrCreateCategory(name: String): BookmarkCategory =
        db.bookmarkCategories().all().map { it.row }.firstOrNull { it.deletedAt == null && it.name.trim().lowercase() == name.lowercase() }
            ?: repos.bookmarkCategories.upsert(BookmarkCategory(id = randomId(), name = name))

    /** createBookmark with no category: the oldest one, or a new "Inbox". */
    private suspend fun firstOrInbox(): BookmarkCategory =
        db.bookmarkCategories().all().map { it.row }.filter { it.deletedAt == null }.minByOrNull { it.createdAt }
            ?: repos.bookmarkCategories.upsert(BookmarkCategory(id = randomId(), name = "Inbox"))

    private suspend fun record(itemId: String, action: String, title: String, diff: String?, restorable: Boolean) =
        repos.history.add(HistoryItem(id = randomId(), module = "bookmark", action = action, itemId = itemId, itemTitle = title, diff = diff, restorable = restorable, timestamp = clock.now()))
}
