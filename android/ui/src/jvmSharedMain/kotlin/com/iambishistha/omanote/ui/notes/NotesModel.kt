package com.iambishistha.omanote.ui.notes

import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.data.note.NoteEdit
import com.iambishistha.omanote.data.note.NoteFolderActions
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.buildFolderStats
import com.iambishistha.omanote.domain.extractAllPreviewableUrls
import com.iambishistha.omanote.domain.folderLastUpdated
import com.iambishistha.omanote.domain.makeNoteFolderKey
import com.iambishistha.omanote.domain.matchesQuery
import com.iambishistha.omanote.domain.normalizeNoteFolderName
import com.iambishistha.omanote.domain.noteFolderDisplayName
import com.iambishistha.omanote.domain.normalizeSearchQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class NoteFolderSortKey(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) { Alphabetical("Alphabetically", com.iambishistha.omanote.ui.icons.Phosphor.SortAscending), LastUpdated("Last updated", com.iambishistha.omanote.ui.icons.Phosphor.ClockCounterClockwise), TotalNotes("Total notes", com.iambishistha.omanote.ui.icons.Phosphor.SortDescending) }

data class NoteFolderSort(val key: NoteFolderSortKey = NoteFolderSortKey.LastUpdated, val descending: Boolean = true)

/** A gallery row (NotesScreen's folderRows): a stored folder, or a name only notes carry ("Uncategorized", a lost folder). */
data class NoteFolderRow(val key: String, val folder: NoteFolder?, val name: String, val notes: List<Note>, val lastUpdated: Long) {
    val id: String? get() = folder?.id
}

/** The folder sheet's summary line (selectedFolderSummary). */
data class NoteFolderSummary(val createdAt: Long, val updatedAt: Long, val hashtagCount: Int, val linkCount: Int)

data class NotesState(val rows: List<NoteFolderRow>, val folders: List<NoteFolder>, val notes: List<Note>, val search: String?, val loading: Boolean) {
    fun row(name: String): NoteFolderRow? = rows.firstOrNull { it.key == normalizeNoteFolderName(name) }
}

class NotesModel(
    repos: Repositories,
    private val actions: NoteActions,
    private val folderActions: NoteFolderActions,
    private val clock: Clock,
    @Suppress("UNUSED_PARAMETER") todayKey: StateFlow<String>,
    private val scope: CoroutineScope,
    private val onError: (String) -> Unit = {},
) {
    private fun act(block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: ActionError) {
            onError(com.iambishistha.omanote.ui.components.friendlyError(e))
        }
    }

    /** Remembered for the process; plan 8 keeps it in Settings (NOTES_FOLDER_SORT_KEY). */
    val sort = MutableStateFlow(NoteFolderSort())
    val search = MutableStateFlow("")
    val editingId = MutableStateFlow<String?>(null)

    val state: StateFlow<NotesState> = combine(repos.notes.observeLive(), repos.noteFolders.observeLive(), sort, search) { notes, folders, sort, rawSearch ->
        val nameById = folders.associate { it.id to it.name }
        val keyOf = makeNoteFolderKey(nameById)
        val stats = buildFolderStats(notes, keyOf, { it.updatedAt }, { it.deletedAt })
        val rows = LinkedHashMap<String, NoteFolderRow>()
        for (folder in folders) rows[normalizeNoteFolderName(folder.name)] = NoteFolderRow(normalizeNoteFolderName(folder.name), folder, folder.name, emptyList(), folder.createdAt)
        for ((key, stat) in stats) {
            val name = noteFolderDisplayName(stat.items.first(), nameById)
            val existing = rows[key]
            rows[key] = if (existing != null) existing.copy(name = name, notes = stat.items.toList(), lastUpdated = folderLastUpdated(stat, existing.lastUpdated))
            else NoteFolderRow(key, null, name, stat.items.toList(), stat.lastUpdated)
        }
        val sorted = rows.values.sortedWith { a, b ->
            var cmp = when (sort.key) {
                NoteFolderSortKey.Alphabetical -> a.name.compareTo(b.name, ignoreCase = true)
                NoteFolderSortKey.LastUpdated -> a.lastUpdated.compareTo(b.lastUpdated)
                NoteFolderSortKey.TotalNotes -> a.notes.size.compareTo(b.notes.size)
            }
            if (cmp == 0) cmp = a.name.compareTo(b.name, ignoreCase = true)
            if (sort.descending) -cmp else cmp
        }
        val query = normalizeSearchQuery(rawSearch)
        val visible = if (query == null) sorted else sorted.filter { row -> row.notes.any { matchesQuery(query, it.title, it.body) } }
        NotesState(visible, folders, notes, query, loading = false)
    }.stateIn(scope, SharingStarted.Eagerly, NotesState(emptyList(), emptyList(), emptyList(), null, loading = true))

    /** A tap on the current key flips the direction; another key starts descending (toggleSort). */
    fun pickSort(key: NoteFolderSortKey) {
        sort.value = sort.value.let { if (it.key == key) it.copy(descending = !it.descending) else NoteFolderSort(key, true) }
    }

    /** The folder's notes oldest first (visibleNotes). */
    fun notesIn(row: NoteFolderRow): List<Note> = row.notes.sortedWith(compareBy<Note> { it.createdAt }.thenBy { it.updatedAt })

    fun summary(row: NoteFolderRow): NoteFolderSummary? {
        val notes = row.notes
        if (row.folder == null && notes.isEmpty()) return null
        val tags = notes.flatMap { n -> n.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() } }.toSet()
        val links = notes.flatMap { extractAllPreviewableUrls(it.title, it.body) }.toSet()
        val created = row.folder?.createdAt ?: notes.minOf { it.createdAt }
        val updated = maxOf(row.folder?.updatedAt ?: 0L, notes.maxOfOrNull { it.updatedAt } ?: 0L)
        return NoteFolderSummary(created, updated, tags.size, links.size)
    }

    /** Leaving the editor: written only if the body changed, so opening and closing doesn't count as an edit. */
    fun save(note: Note, body: String) {
        if (editingId.value == note.id) editingId.value = null
        val trimmed = body.trim()
        if (trimmed.isEmpty() || trimmed == note.body.trim()) return
        act { actions.update(note.id, NoteEdit(body = trimmed, title = note.title, folderId = note.folderId, folderName = note.folderName)) }
    }

    /** Saving while still editing (a pause in typing): written if changed, and the editor stays open. */
    fun autosave(note: Note, body: String) {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || trimmed == note.body.trim()) return
        act { actions.update(note.id, NoteEdit(body = trimmed, title = note.title, folderId = note.folderId, folderName = note.folderName)) }
    }

    fun delete(note: Note, onDeleted: (String, () -> Unit) -> Unit) = act {
        actions.delete(note.id)
        onDeleted(note.title ?: note.body) { act { actions.restore(note.id) } }
    }

    /** Folder writes report the refusal instead of throwing; a duplicate reads the web's "Folder name already exists". */
    suspend fun createFolder(name: String, icon: String?, color: String?): String? = attempt { folderActions.create(name, icon, color) }

    suspend fun updateFolder(id: String, name: String, icon: String?, color: String?): String? = attempt { folderActions.update(id, name, icon, color) }

    fun setPinned(id: String, pinned: Boolean) = act { folderActions.setPinned(id, pinned) }

    fun deleteFolder(id: String, withNotes: Boolean) = act { if (withNotes) folderActions.deleteWithNotes(id) else folderActions.delete(id) }

    private suspend fun attempt(block: suspend () -> Unit): String? = try {
        block()
        null
    } catch (e: ActionError) {
        com.iambishistha.omanote.ui.components.friendlyError(e)
    }
}
