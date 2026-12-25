package com.iambishistha.omanote.data.note

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.sync.ANOTHER_DEVICE
import com.iambishistha.omanote.data.sync.asConflictCopy
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.isRefusedAsTooLong
import com.iambishistha.omanote.domain.randomId

data class NewNote(val body: String, val createdDateKey: String, val title: String? = null, val folderId: String? = null, val folderName: String? = null,
    /** Set for one made elsewhere (the browser's extension): its own id and time. */
    val id: String? = null, val createdAt: Long? = null)

data class NoteEdit(val body: String, val title: String? = null, val folderId: String? = null, val folderName: String? = null)

/** The note title history records: the title, else the first body line (noteTitle in convex/notes.ts). */
internal fun noteTitle(title: String?, body: String): String = title ?: body.split("\n")[0]

private const val TOO_LONG = "Note is too long"

/** convex/notes.ts's note rules. Each action is one Room transaction with its history row. */
class NoteActions(private val db: OmanoteDb, private val repos: Repositories, val clock: Clock) {
    suspend fun note(id: String): Note? = db.notes().get(id)?.row

    suspend fun create(input: NewNote): Note = db.transaction {
        if (isRefusedAsTooLong(input.body)) throw ActionError(TOO_LONG)
        val folder = input.folderId?.let { liveFolder(it) ?: throw ActionError("Folder not found") }
        val folderId = input.folderId ?: ensureNoteFolder(input.folderName)
        val note = repos.notes.upsert(
            Note(
                id = input.id ?: randomId(), createdAt = input.createdAt ?: 0, title = input.title, body = input.body, folderId = folderId,
                folderName = folder?.name ?: input.folderName?.trim()?.ifEmpty { null },
                createdDateKey = input.createdDateKey,
            ),
        )
        record(note.id, "created", noteTitle(input.title, input.body), null, restorable = false)
        note
    }

    suspend fun update(id: String, edit: NoteEdit): Note = db.transaction {
        val note = note(id)?.takeIf { it.deletedAt == null } ?: throw ActionError("Not found")
        if (edit.body != note.body && isRefusedAsTooLong(edit.body, note.body)) throw ActionError(TOO_LONG)
        val folder = edit.folderId?.let { liveFolder(it) ?: throw ActionError("Folder not found") }
        val folderId = edit.folderId ?: ensureNoteFolder(edit.folderName)
        val saved = repos.notes.upsert(note.copy(title = edit.title, body = edit.body, folderId = folderId, folderName = folder?.name ?: edit.folderName?.trim()?.ifEmpty { null }))
        record(id, "edited", noteTitle(edit.title, edit.body), "Updated note content", restorable = false)
        saved
    }

    /**
     * An editor's text. [basedOn] is the body the editor started from: when the note has changed
     * since (an edit that synced in while it was open), that version is kept beside this one. A note
     * deleted meanwhile on another device comes back from Trash: the edit wins. One deleted here doesn't.
     */
    suspend fun saveBody(id: String, body: String, basedOn: String) = db.transaction {
        val note = note(id) ?: throw ActionError("Not found")
        if (note.deletedAt != null && id in deletedHere) return@transaction
        if (note.body == body && note.deletedAt == null) return@transaction
        if (isRefusedAsTooLong(body, note.body)) throw ActionError(TOO_LONG)
        if (note.body != basedOn && note.body.isNotBlank()) repos.notes.upsert(note.asConflictCopy(randomId(), ANOTHER_DEVICE))
        repos.notes.upsert(note.copy(body = body, deletedAt = null))
        record(id, "edited", noteTitle(note.title, body), "Updated note content", restorable = false)
    }

    /** Deleted on this device since the app started: an editor still open on one mustn't bring it back. */
    private val deletedHere: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    suspend fun delete(id: String) {
        db.transaction {
            val note = note(id)?.takeIf { it.deletedAt == null } ?: return@transaction
            softDelete(note, clock.now())
        }
    }

    suspend fun restore(id: String) {
        db.transaction {
            val note = note(id)?.takeIf { it.deletedAt != null } ?: return@transaction
            deletedHere -= id
            repos.notes.restore(id)
            record(id, "edited", noteTitle(note.title, note.body), "Restored note", restorable = false)
        }
    }

    /** For NoteFolderActions.deleteWithNotes. Call inside a transaction. */
    internal suspend fun softDelete(note: Note, at: Long) {
        deletedHere += note.id
        repos.notes.softDelete(note.id, at)
        record(note.id, "deleted", noteTitle(note.title, note.body), null, restorable = true)
    }

    private suspend fun liveFolder(id: String): NoteFolder? = db.noteFolders().get(id)?.row?.takeIf { it.deletedAt == null }

    /** Finds the folder by name, case-insensitively, or makes it; a match takes the new spelling (ensureNoteFolder). */
    private suspend fun ensureNoteFolder(name: String?): String? {
        val trimmed = name?.trim()?.ifEmpty { null } ?: return null
        val existing = db.noteFolders().all().map { it.row }.firstOrNull { it.deletedAt == null && it.name.lowercase() == trimmed.lowercase() }
        if (existing != null) return repos.noteFolders.upsert(existing.copy(name = trimmed)).id
        return repos.noteFolders.upsert(NoteFolder(id = randomId(), name = trimmed)).id
    }

    private suspend fun record(itemId: String, action: String, title: String, diff: String?, restorable: Boolean) =
        repos.history.add(HistoryItem(id = randomId(), module = "note", action = action, itemId = itemId, itemTitle = title, diff = diff, restorable = restorable, timestamp = clock.now()))
}
