package com.iambishistha.omanote.data.todo

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.randomId

/**
 * Todo folder rules from convex/todos.ts (createTodoFolder, updateTodoFolder,
 * setTodoFolderPinned, deleteTodoFolder, deleteTodoFolderWithTodos). Folders are
 * soft-deleted here, so the 30-day Trash covers them like everything else.
 */
class FolderActions(
    private val db: OmanoteDb,
    private val repos: Repositories,
    private val clock: Clock,
    private val todoActions: TodoActions,
) {
    suspend fun create(name: String, icon: String? = null, color: String? = null): TodoFolder {
        val clean = validName(name)
        return db.transaction {
            if (todoActions.findFolderByName(clean) != null) throw ActionError("Folder already exists")
            repos.todoFolders.upsert(TodoFolder(id = randomId(), name = clean, icon = icon, color = color, createdAt = clock.now()))
        }
    }

    /** The "Others" folder, created if there isn't one yet. */
    suspend fun ensureOthers(): TodoFolder = db.transaction { todoActions.resolveFolder(null, TodoActions.DEFAULT_TODO_FOLDER_NAME) }

    /** A rename writes through to every todo's denormalised `folderName`. */
    suspend fun rename(id: String, name: String) {
        val clean = validName(name)
        db.transaction {
            val folder = folder(id)
            val existing = todoActions.findFolderByName(clean)
            if (existing != null && existing.id != id) throw ActionError("Folder already exists")
            repos.todoFolders.upsert(folder.copy(name = clean))
            for (todo in db.todos().byFolder(id)) repos.todos.upsert(todo.row.copy(folderName = clean))
        }
    }

    /** Icon and colour only: the todos are left alone (`appearanceOnly`). */
    suspend fun setAppearance(id: String, icon: String?, color: String?) {
        db.transaction { repos.todoFolders.upsert(folder(id).copy(icon = icon, color = color)) }
    }

    suspend fun setPinned(id: String, pinned: Boolean) {
        db.transaction { repos.todoFolders.upsert(folder(id).copy(pinned = pinned)) }
    }

    /** Deletes the folder and moves its todos to "Others". Deleting "Others" itself changes nothing. */
    suspend fun delete(id: String) {
        val moved = db.transaction {
            val folder = folder(id)
            if (folder.name.trim().lowercase() == TodoActions.DEFAULT_TODO_FOLDER_NAME.lowercase()) return@transaction emptyList()
            val fallback = todoActions.resolveFolder(null, TodoActions.DEFAULT_TODO_FOLDER_NAME)
            val todos = db.todos().byFolder(id).map { it.row }
            for (todo in todos) repos.todos.upsert(todo.copy(folderId = fallback.id, folderName = fallback.name))
            repos.todoFolders.softDelete(id)
            todos.map { it.id }
        }
        todoActions.notifyChanged(moved)
    }

    /**
     * Deletes the folder and every live todo in it, each recorded as a restorable deletion. A page's
     * own todos aren't shown in the folder, so they aren't deleted with it: they move to "Others"
     * (or stay put when the folder is "Others" itself) and stay in their page.
     */
    suspend fun deleteWithTodos(id: String) {
        val changed = db.transaction {
            val folder = folder(id)
            val now = clock.now()
            val (inPages, todos) = db.todos().byFolder(id).map { it.row }.filter { it.deletedAt == null }.partition { it.pageId != null }
            for (todo in todos) todoActions.softDelete(todo, now)
            repos.todoFolders.softDelete(id, now)
            val moved = if (inPages.isEmpty() || folder.name.trim().lowercase() == TodoActions.DEFAULT_TODO_FOLDER_NAME.lowercase()) {
                emptyList()
            } else {
                val fallback = todoActions.resolveFolder(null, TodoActions.DEFAULT_TODO_FOLDER_NAME)
                inPages.onEach { repos.todos.upsert(it.copy(folderId = fallback.id, folderName = fallback.name)) }
            }
            (todos + moved).map { it.id }
        }
        todoActions.notifyChanged(changed)
    }

    private suspend fun folder(id: String): TodoFolder =
        db.todoFolders().get(id)?.row?.takeIf { it.deletedAt == null } ?: throw ActionError("Folder not found")

    private fun validName(name: String): String {
        if (name.length > MAX_FOLDER_NAME_LENGTH) throw ActionError("Folder name is too long")
        return name.trim().ifEmpty { throw ActionError("Folder name is required") }
    }

    companion object {
        /** The server bounds the encrypted name at 2048 characters, documented as a 200-character name. */
        const val MAX_FOLDER_NAME_LENGTH = 200
    }
}
