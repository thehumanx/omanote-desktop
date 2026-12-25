package com.iambishistha.omanote.ui.bookmarks

import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.bookmark.BookmarkCategoryActions
import com.iambishistha.omanote.data.bookmark.BookmarkEdit
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.matchesQuery
import com.iambishistha.omanote.domain.normalizeSearchQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class BookmarkSortKey(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) { Alphabetical("Alphabetically", com.iambishistha.omanote.ui.icons.Phosphor.SortAscending), LastUpdated("Last updated", com.iambishistha.omanote.ui.icons.Phosphor.ClockCounterClockwise), TotalBookmarks("Total bookmarks", com.iambishistha.omanote.ui.icons.Phosphor.SortDescending) }

data class BookmarkSort(val key: BookmarkSortKey = BookmarkSortKey.LastUpdated, val descending: Boolean = true)

/** A gallery row: one category, or the one "Saved" row every saved-named category (and orphan) folds into. */
data class BookmarkRow(val key: String, val category: BookmarkCategory?, val name: String, val bookmarks: List<Bookmark>, val lastUpdated: Long)

data class BookmarksState(val rows: List<BookmarkRow>, val categories: List<BookmarkCategory>, val loading: Boolean) {
    fun row(key: String): BookmarkRow? = rows.firstOrNull { it.key == key }
}

/** isSavedCategoryName. */
fun isSavedCategoryName(name: String) = name.trim().lowercase() == "saved"

private fun updatedAt(b: Bookmark) = b.updatedAt ?: b.createdAt

class BookmarksModel(
    repos: Repositories,
    private val actions: BookmarkActions,
    private val categoryActions: BookmarkCategoryActions,
    private val scope: CoroutineScope,
    private val onError: (String) -> Unit = {},
) {
    private fun act(block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: Exception) {
            if (!com.iambishistha.omanote.ui.components.isActionFailure(e)) throw e
            onError(com.iambishistha.omanote.ui.components.friendlyError(e))
        }
    }

    /** Remembered for the process; plan 8 persists them (BOOKMARKS_CATEGORY_SORT_KEY, BOOKMARKS_ITEM_SORT_DIRECTION_KEY). */
    val sort = MutableStateFlow(BookmarkSort())
    val newestFirst = MutableStateFlow(true)
    val search = MutableStateFlow("")

    val state: StateFlow<BookmarksState> = combine(repos.bookmarks.observeLive(), repos.bookmarkCategories.observeLive(), sort, search) { bookmarks, categories, sort, rawSearch ->
        val saved = categories.filter { isSavedCategoryName(it.name) }.sortedBy { it.createdAt }
        val savedIds = saved.map { it.id }.toSet()
        val liveIds = categories.map { it.id }.toSet()
        val savedKey = saved.firstOrNull()?.id ?: SAVED_KEY
        val query = normalizeSearchQuery(rawSearch)
        // A page's links stay in the page.
        val own = bookmarks.filter { it.pageId == null }
        val visible = if (query == null) own else own.filter { matchesQuery(query, it.title, it.url, it.description, it.siteName) }
        // Every saved-named category, and a bookmark whose category is gone, fold into one "Saved" row.
        val byRow = visible.groupBy { if (it.categoryId in savedIds || it.categoryId !in liveIds) savedKey else it.categoryId }
        val rows = mutableListOf<BookmarkRow>()
        for (c in categories.filter { !isSavedCategoryName(it.name) }) {
            val items = byRow[c.id].orEmpty()
            if (query != null && items.isEmpty()) continue
            rows += BookmarkRow(c.id, c, c.name, items, maxOf(c.createdAt, items.maxOfOrNull(::updatedAt) ?: 0L))
        }
        val savedItems = byRow[savedKey].orEmpty()
        if (saved.isNotEmpty() || savedItems.isNotEmpty()) {
            if (query == null || savedItems.isNotEmpty()) rows += BookmarkRow(savedKey, saved.firstOrNull(), "Saved", savedItems, maxOf(saved.firstOrNull()?.createdAt ?: 0L, savedItems.maxOfOrNull(::updatedAt) ?: 0L))
        }
        val sorted = rows.sortedWith { a, b ->
            var cmp = when (sort.key) {
                BookmarkSortKey.Alphabetical -> a.name.compareTo(b.name, ignoreCase = true)
                BookmarkSortKey.LastUpdated -> a.lastUpdated.compareTo(b.lastUpdated)
                BookmarkSortKey.TotalBookmarks -> a.bookmarks.size.compareTo(b.bookmarks.size)
            }
            if (cmp == 0) cmp = a.name.compareTo(b.name, ignoreCase = true)
            if (sort.descending) -cmp else cmp
        }
        BookmarksState(sorted, categories, loading = false)
    }.stateIn(scope, SharingStarted.Eagerly, BookmarksState(emptyList(), emptyList(), loading = true))

    fun pickSort(key: BookmarkSortKey) {
        sort.value = sort.value.let { if (it.key == key) it.copy(descending = !it.descending) else BookmarkSort(key, true) }
    }

    fun bookmarksIn(row: BookmarkRow, newest: Boolean): List<Bookmark> =
        if (newest) row.bookmarks.sortedByDescending { it.createdAt } else row.bookmarks.sortedBy { it.createdAt }

    fun save(bookmark: Bookmark, url: String, categoryId: String) = act { actions.update(bookmark.id, BookmarkEdit(url.trim(), categoryId)) }

    fun delete(bookmark: Bookmark, onDeleted: (String, () -> Unit) -> Unit) = act {
        actions.delete(bookmark.id)
        onDeleted(bookmark.title.ifBlank { bookmark.url }) { act { actions.restore(bookmark.id) } }
    }

    suspend fun createCategory(name: String, icon: String?, color: String?): String? = attempt { categoryActions.create(name, icon, color) }

    suspend fun updateCategory(id: String, name: String, icon: String?, color: String?): String? = attempt { categoryActions.update(id, name, icon, color) }

    fun setPinned(id: String, pinned: Boolean) = act { categoryActions.setPinned(id, pinned) }

    fun deleteCategory(id: String, withBookmarks: Boolean) = act { if (withBookmarks) categoryActions.deleteWithBookmarks(id) else categoryActions.delete(id) }

    private suspend fun attempt(block: suspend () -> Unit): String? = try {
        block()
        null
    } catch (e: Exception) {
        if (!com.iambishistha.omanote.ui.components.isActionFailure(e)) throw e
        com.iambishistha.omanote.ui.components.friendlyError(e)
    }

    companion object {
        /** The "Saved" row's key while no saved-named category exists (LINKED_ARTIFACT_SAVED_CATEGORY_ID). */
        const val SAVED_KEY = "__saved__"
    }
}
