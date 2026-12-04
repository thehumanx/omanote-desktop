package com.iambishistha.omanote.data.bookmark

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.data.todo.FolderActions
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.randomId

/** convex/bookmarks.ts's category rules. */
class BookmarkCategoryActions(private val db: OmanoteDb, private val repos: Repositories, private val clock: Clock) {
    private val bookmarks = BookmarkActions(db, repos, clock)

    suspend fun create(name: String, icon: String? = null, color: String? = null): BookmarkCategory {
        val clean = validName(name)
        return repos.bookmarkCategories.upsert(BookmarkCategory(id = randomId(), name = clean, icon = icon, color = color))
    }

    suspend fun update(id: String, name: String, icon: String?, color: String?) {
        db.transaction {
            val category = category(id)
            repos.bookmarkCategories.upsert(category.copy(name = validName(name), icon = icon, color = color))
        }
    }

    suspend fun setPinned(id: String, pinned: Boolean) {
        db.transaction { repos.bookmarkCategories.upsert(category(id).copy(pinned = pinned)) }
    }

    /** Its bookmarks stay, pointing at it; they show under "Uncategorized" (deleteBookmarkCategory). */
    suspend fun delete(id: String) {
        db.transaction {
            live(id) ?: return@transaction
            repos.bookmarkCategories.softDelete(id)
        }
    }

    suspend fun deleteWithBookmarks(id: String) {
        db.transaction {
            live(id) ?: return@transaction
            val now = clock.now()
            for (b in db.bookmarks().all().map { it.row }.filter { it.categoryId == id && it.deletedAt == null && it.pageId == null }) bookmarks.softDelete(b, now)
            repos.bookmarkCategories.softDelete(id, now)
        }
    }

    private suspend fun live(id: String): BookmarkCategory? = db.bookmarkCategories().get(id)?.row?.takeIf { it.deletedAt == null }

    private suspend fun category(id: String): BookmarkCategory = live(id) ?: throw ActionError("Category not found")

    private fun validName(name: String): String {
        if (name.length > FolderActions.MAX_FOLDER_NAME_LENGTH) throw ActionError("Folder name is too long")
        return name.trim().ifEmpty { throw ActionError("Category name is required") }
    }
}
