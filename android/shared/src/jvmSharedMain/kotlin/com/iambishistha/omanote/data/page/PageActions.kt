package com.iambishistha.omanote.data.page

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.trash.deletedTogether
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.emptyPageDoc
import com.iambishistha.omanote.domain.pageDocToHashtags
import com.iambishistha.omanote.domain.pageDocToPreview
import com.iambishistha.omanote.domain.randomId

data class PageEdit(val docJson: String, val title: String? = null, val icon: String? = null, val color: String? = null)

/** An untitled page's name in history (convex/pages.ts's UNTITLED). */
const val UNTITLED_CANVAS = "Untitled canvas"

/**
 * convex/pages.ts's rules. A page owns the todos and bookmarks its checklist and link blocks
 * made (`pageId`): deleting the page deletes them, restoring it brings them back.
 */
class PageActions(private val db: OmanoteDb, private val repos: Repositories, val clock: Clock, private val todoActions: TodoActions) {
    suspend fun page(id: String): Page? = db.pages().get(id)?.row

    suspend fun create(createdDateKey: String): Page = db.transaction {
        val now = clock.now()
        val page = repos.pages.upsert(Page(id = randomId(), docJson = emptyPageDoc(), preview = "", hashtags = emptyList(), createdDateKey = createdDateKey, editedAt = now))
        record(page.id, "created", UNTITLED_CANVAS, null, restorable = false)
        page
    }

    /** One autosave: the document, title, icon and colour, with the preview and hashtags derived from them. */
    suspend fun update(id: String, edit: PageEdit): Page = db.transaction {
        val page = live(id)
        repos.pages.upsert(
            page.copy(
                title = edit.title, icon = edit.icon, color = edit.color, docJson = edit.docJson,
                preview = pageDocToPreview(edit.docJson), hashtags = pageDocToHashtags(edit.docJson, edit.title),
            ),
        )
    }

    /** Pin and hide aren't edits: `updatedAt` moves, `editedAt` stays (setPageFlags). */
    suspend fun setFlags(id: String, pinned: Boolean? = null, hidden: Boolean? = null) {
        db.transaction {
            val page = live(id)
            repos.pages.upsert(page.copy(pinned = pinned ?: page.pinned, hidden = hidden ?: page.hidden))
        }
    }

    suspend fun delete(id: String) {
        val todoIds = db.transaction {
            val page = page(id)?.takeIf { it.deletedAt == null } ?: return@transaction emptyList()
            val now = clock.now()
            repos.pages.softDelete(id, now)
            val todos = db.todos().byPage(id).map { it.row }.filter { it.deletedAt == null }
            todos.forEach { repos.todos.softDelete(it.id, now) }
            db.bookmarks().byPage(id).map { it.row }.filter { it.deletedAt == null }.forEach { repos.bookmarks.softDelete(it.id, now) }
            record(id, "deleted", page.title ?: UNTITLED_CANVAS, null, restorable = true)
            todos.map { it.id }
        }
        todoActions.notifyChanged(todoIds)
    }

    suspend fun restore(id: String) {
        val todoIds = db.transaction {
            val page = page(id)?.takeIf { it.deletedAt != null } ?: return@transaction emptyList()
            repos.pages.restore(id)
            // Only what went with the page: a todo or link removed from it earlier stays deleted.
            val todos = db.todos().byPage(id).map { it.row }.filter { deletedTogether(it.deletedAt, page.deletedAt) }
            todos.forEach { repos.todos.restore(it.id) }
            db.bookmarks().byPage(id).map { it.row }.filter { deletedTogether(it.deletedAt, page.deletedAt) }.forEach { repos.bookmarks.restore(it.id) }
            record(id, "edited", page.title ?: UNTITLED_CANVAS, "Restored canvas", restorable = false)
            todos.map { it.id }
        }
        todoActions.notifyChanged(todoIds)
    }

    private suspend fun live(id: String): Page = page(id)?.takeIf { it.deletedAt == null } ?: throw ActionError("Not found")

    private suspend fun record(itemId: String, action: String, title: String, diff: String?, restorable: Boolean) =
        repos.history.add(HistoryItem(id = randomId(), module = "page", action = action, itemId = itemId, itemTitle = title, diff = diff, restorable = restorable, timestamp = clock.now()))
}
