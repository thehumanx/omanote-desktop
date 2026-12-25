package com.iambishistha.omanote.data.inbox

import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.bookmark.NewBookmark
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.system.share.shareFolderFor
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Turns what the browser saved into items (spec 2026-12-24-extension-to-app). */
class InboxActions(private val db: OmanoteDb, private val notes: NoteActions, private val todos: TodoActions, private val bookmarks: BookmarkActions) {
    private val one = Mutex()

    /**
     * Adds [save], unless its item is or was here already: a save can come twice, and one deleted since
     * stays deleted. Returns a new bookmark, whose preview is still to be fetched.
     */
    suspend fun add(save: InboxSave): Bookmark? = one.withLock {
        when (save.type) {
            "note" -> {
                if (notes.note(save.id) != null || erased("notes", save.id)) return null
                val folder = save.folderId?.takeIf { id -> db.noteFolders().get(id)?.let { it.row.deletedAt == null } == true }
                notes.create(NewNote(save.text!!, save.dateKey, folderId = folder, folderName = save.folderName.takeIf { folder == null }, id = save.id, createdAt = save.savedAt))
                null
            }
            "todo" -> {
                if (todos.todo(save.id) != null || erased("todos", save.id)) return null
                val folder = save.folderId?.takeIf { id -> db.todoFolders().get(id)?.let { it.row.deletedAt == null } == true }
                todos.create(NewTodo(save.text!!, save.dateKey, dueDateKey = save.dateKey, folderId = folder, folderName = save.folderName.takeIf { folder == null }, id = save.id, createdAt = save.savedAt))
                null
            }
            else -> {
                if (bookmarks.bookmark(save.id) != null || erased("bookmarks", save.id)) return null
                val folder = save.folderId?.takeIf { id -> db.bookmarkCategories().get(id)?.let { it.row.deletedAt == null } == true }
                // With no folder, the one the phone's Share would choose.
                val name = save.folderName?.takeIf { it.isNotBlank() } ?: shareFolderFor(save.url!!)
                bookmarks.create(NewBookmark(save.url!!, save.dateKey, categoryId = folder, categoryName = name, id = save.id, createdAt = save.savedAt))
            }
        }
    }

    private suspend fun erased(kind: String, id: String) = db.sync().tombstone(kind, id) != null
}
