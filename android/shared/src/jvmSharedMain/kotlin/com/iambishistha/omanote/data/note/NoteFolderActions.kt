package com.iambishistha.omanote.data.note

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.data.todo.FolderActions
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.UNCATEGORIZED_FOLDER_LABEL
import com.iambishistha.omanote.domain.isUncategorizedFolderName
import com.iambishistha.omanote.domain.randomId

/** convex/notes.ts's note-folder rules, plus the screen's reserved "Uncategorized" name. */
class NoteFolderActions(private val db: OmanoteDb, private val repos: Repositories, private val clock: Clock) {
    private val notes = NoteActions(db, repos, clock)

    suspend fun create(name: String, icon: String? = null, color: String? = null): NoteFolder = db.transaction {
        val clean = validName(name)
        if (findByName(clean) != null) throw ActionError("Folder already exists")
        repos.noteFolders.upsert(NoteFolder(id = randomId(), name = clean, icon = icon, color = color))
    }

    suspend fun update(id: String, name: String, icon: String?, color: String?) {
        db.transaction {
            val folder = folder(id)
            val clean = validName(name)
            val existing = findByName(clean)
            if (existing != null && existing.id != id) throw ActionError("Folder already exists")
            repos.noteFolders.upsert(folder.copy(name = clean, icon = icon, color = color))
        }
    }

    suspend fun setPinned(id: String, pinned: Boolean) {
        db.transaction { repos.noteFolders.upsert(folder(id).copy(pinned = pinned)) }
    }

    /** Its notes move to "Uncategorized" (deleteNoteFolder). */
    suspend fun delete(id: String) {
        db.transaction {
            val folder = liveFolder(id) ?: return@transaction
            for (note in db.notes().byFolder(folder.id).map { it.row }) repos.notes.upsert(note.copy(folderId = null, folderName = null))
            repos.noteFolders.softDelete(folder.id)
        }
    }

    /** Its live notes are deleted too, each a restorable history row (deleteNoteFolderWithNotes). */
    suspend fun deleteWithNotes(id: String) {
        db.transaction {
            val folder = liveFolder(id) ?: return@transaction
            val now = clock.now()
            for (note in db.notes().byFolder(folder.id).map { it.row }.filter { it.deletedAt == null }) notes.softDelete(note, now)
            repos.noteFolders.softDelete(folder.id, now)
        }
    }

    private suspend fun liveFolder(id: String): NoteFolder? = db.noteFolders().get(id)?.row?.takeIf { it.deletedAt == null }

    private suspend fun folder(id: String): NoteFolder = liveFolder(id) ?: throw ActionError("Folder not found")

    private suspend fun findByName(name: String): NoteFolder? =
        db.noteFolders().all().map { it.row }.firstOrNull { it.deletedAt == null && it.name.lowercase() == name.lowercase() }

    private fun validName(name: String): String {
        if (name.length > FolderActions.MAX_FOLDER_NAME_LENGTH) throw ActionError("Folder name is too long")
        val clean = name.trim().ifEmpty { throw ActionError("Folder name is required") }
        if (isUncategorizedFolderName(clean)) throw ActionError("\"$UNCATEGORIZED_FOLDER_LABEL\" is reserved")
        return clean
    }
}
