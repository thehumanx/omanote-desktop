package com.iambishistha.omanote.ui.pages

import com.iambishistha.omanote.data.page.PageActions
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The Pages section's two lists, each most recently edited first. */
data class PagesState(val pinned: List<Page>, val others: List<Page>, val loading: Boolean) {
    val isEmpty: Boolean get() = pinned.isEmpty() && others.isEmpty()
}

/** The last edit to a page's writing; pinning and hiding don't count. */
private fun Page.lastEdit(): Long = editedAt ?: updatedAt

/** Every page that isn't in Trash, pinned ones first (spec 2026-11-25-android-pages-section). */
fun pagesSectionState(pages: List<Page>): PagesState {
    val live = pages.filter { it.deletedAt == null }.sortedByDescending { it.lastEdit() }
    return PagesState(pinned = live.filter { it.pinned == true }, others = live.filter { it.pinned != true }, loading = false)
}

class PagesModel(
    repos: Repositories,
    private val pages: PageActions,
    private val today: StateFlow<String>,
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

    val state: StateFlow<PagesState> = repos.pages.observeLive().map(::pagesSectionState)
        .stateIn(scope, SharingStarted.Eagerly, PagesState(emptyList(), emptyList(), loading = true))

    fun togglePin(page: Page) = act { pages.setFlags(page.id, pinned = page.pinned != true) }

    fun toggleHidden(page: Page) = act { pages.setFlags(page.id, hidden = page.hidden != true) }

    fun delete(page: Page, onDeleted: (String, () -> Unit) -> Unit) = act {
        pages.delete(page.id)
        onDeleted(page.title?.takeIf { it.isNotBlank() } ?: "Untitled page") { act { pages.restore(page.id) } }
    }

    /** "New page": an untitled page on today's canvas, handed to [onCreated] to open. */
    fun create(onCreated: (String) -> Unit) = act { onCreated(pages.create(today.value).id) }
}
