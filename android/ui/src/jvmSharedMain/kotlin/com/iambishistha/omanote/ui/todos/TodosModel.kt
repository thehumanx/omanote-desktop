package com.iambishistha.omanote.ui.todos

import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.DeleteOutcome
import com.iambishistha.omanote.data.todo.FolderActions
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.data.todo.TodoEdit
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.buildFolderStats
import com.iambishistha.omanote.domain.folderLastUpdated
import com.iambishistha.omanote.domain.parseVirtualOccurrenceId
import com.iambishistha.omanote.domain.todoFolderKey
import com.iambishistha.omanote.domain.todoFolderProgress
import com.iambishistha.omanote.ui.canvas.RecurringDeletePrompt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class FolderSortKey(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) { Alphabetical("Alphabetically", com.iambishistha.omanote.ui.icons.Phosphor.SortAscending), LastUpdated("Last updated", com.iambishistha.omanote.ui.icons.Phosphor.ClockCounterClockwise), TotalTodos("Most todos", com.iambishistha.omanote.ui.icons.Phosphor.SortDescending) }

data class FolderSort(val key: FolderSortKey = FolderSortKey.LastUpdated, val descending: Boolean = true)

/** A folder card's numbers (folder-stats.ts) and the todos it holds, completions included. */
data class FolderCard(val folder: TodoFolder, val items: List<Todo>, val done: Int, val total: Int, val lastUpdated: Long)

data class TodosState(val cards: List<FolderCard>, val todos: List<Todo>, val todayKey: String, val loading: Boolean)

/** A row ticked in Active stays put, checked, for TODO_COMPLETION_EXIT_MS before it moves to Done. */
const val TODO_COMPLETION_EXIT_MS = 360L

class TodosModel(
    repos: Repositories,
    private val actions: TodoActions,
    private val folderActions: FolderActions,
    private val clock: Clock,
    todayKey: StateFlow<String>,
    private val scope: CoroutineScope,
    /** A write the rules refused: shown as a toast, and nothing was changed (spec: Error handling). */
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

    /** Remembered for the process; plan 8 keeps it in Settings (usePersistedFolderSort). */
    val sort = MutableStateFlow(FolderSort())
    val doneTab = MutableStateFlow(false)
    val exiting = MutableStateFlow<Set<String>>(emptySet())
    val recurringDelete = MutableStateFlow<RecurringDeletePrompt?>(null)
    val editing = MutableStateFlow<Todo?>(null)

    val state: StateFlow<TodosState> = combine(repos.todos.observeLive(), repos.todoFolders.observeLive(), sort, todayKey) { todos, folders, sort, today ->
        val effective = folders.ifEmpty { listOf(TodoFolder(id = OTHERS_PLACEHOLDER_ID, name = "Others")) }
        val keyOf = todoFolderKey(effective)
        // A page's todos stay in the page.
        val stats = buildFolderStats(todos.filter { it.pageId == null }, keyOf, { it.updatedAt }, { it.deletedAt })
        val cards = effective.map { folder ->
            val items = stats[folder.id]?.items.orEmpty()
            val (done, total) = todoFolderProgress(items, today)
            FolderCard(folder, items, done, total, folderLastUpdated(stats[folder.id], folder.createdAt))
        }
        val sorted = cards.sortedWith { a, b ->
            var cmp = when (sort.key) {
                FolderSortKey.Alphabetical -> a.folder.name.compareTo(b.folder.name, ignoreCase = true)
                FolderSortKey.LastUpdated -> a.lastUpdated.compareTo(b.lastUpdated)
                FolderSortKey.TotalTodos -> a.total.compareTo(b.total)
            }
            if (cmp == 0) cmp = a.folder.name.compareTo(b.folder.name, ignoreCase = true)
            if (sort.descending) -cmp else cmp
        }
        TodosState(sorted, todos, today, loading = false)
    }.stateIn(scope, SharingStarted.Eagerly, TodosState(emptyList(), emptyList(), todayKey.value, loading = true))

    fun folderItems(folderId: String): List<Todo> = state.value.cards.firstOrNull { it.folder.id == folderId }?.items.orEmpty()

    /** Sort menu: picking the current key flips the direction; a new key starts descending. */
    fun pickSort(key: FolderSortKey) {
        sort.value = sort.value.let { if (it.key == key) it.copy(descending = !it.descending) else FolderSort(key, true) }
    }

    fun toggle(todo: Todo) = act {
        if (todo.status == "open" && !doneTab.value) {
            exiting.value = exiting.value + todo.id
            actions.toggle(todo.id)
            delay(TODO_COMPLETION_EXIT_MS)
            exiting.value = exiting.value - todo.id
        } else {
            actions.toggle(todo.id)
        }
    }

    /** A gallery row's checkbox: a todo, a completion, or a series occurrence by its virtual id. */
    fun toggleId(id: String) = act { actions.toggle(id) }

    fun delete(todo: Todo, onDeleted: (String, () -> Unit) -> Unit) = act {
        when (val outcome = actions.delete(todo.id)) {
            is DeleteOutcome.Deleted -> onDeleted(todo.title) { act { actions.restore(outcome.todoId) } }
            is DeleteOutcome.NeedsScope -> recurringDelete.value = RecurringDeletePrompt(outcome.masterId, outcome.occurrenceDateKey, outcome.title)
        }
    }

    /** [onDeleted] gets the title and an undo, as [delete]'s does. */
    fun deleteScope(choice: String, onDeleted: (String, () -> Unit) -> Unit) = act {
        val prompt = recurringDelete.value ?: return@act
        recurringDelete.value = null
        val before = actions.todo(prompt.masterId) ?: return@act
        when (choice) {
            "day" -> actions.deleteOccurrence(prompt.masterId, prompt.occurrenceDateKey)
            "future" -> actions.truncateSeries(prompt.masterId, prompt.occurrenceDateKey)
            else -> actions.deleteSeries(prompt.masterId)
        }
        onDeleted(prompt.title) { act { actions.undoSeriesDelete(before) } }
    }

    fun openEditor(todo: Todo) = act { editing.value = actions.todo(parseVirtualOccurrenceId(todo.id)?.first ?: todo.id) }

    fun save(id: String, edit: TodoEdit) = act {
        editing.value = null
        actions.update(id, edit)
    }

    fun toggleFromEditor(todo: Todo) = act {
        editing.value = null
        actions.toggle(todo.id)
    }

    /** Folder writes report the server's refusal ("Folder already exists") instead of throwing. */
    suspend fun createFolder(name: String, icon: String?, color: String?): String? = attempt { folderActions.create(name, icon, color) }

    suspend fun renameFolder(id: String, name: String): String? = attempt { folderActions.rename(realFolderId(id), name) }

    suspend fun setAppearance(id: String, icon: String?, color: String?): String? = attempt { folderActions.setAppearance(realFolderId(id), icon, color) }

    fun setPinned(id: String, pinned: Boolean) = act { folderActions.setPinned(realFolderId(id), pinned) }

    /** The placeholder "Others" card has no row yet: editing it creates the real folder first. */
    private suspend fun realFolderId(id: String): String = if (id == OTHERS_PLACEHOLDER_ID) folderActions.ensureOthers().id else id

    fun deleteFolder(id: String, withTodos: Boolean) = act {
        if (withTodos) folderActions.deleteWithTodos(id) else folderActions.delete(id)
    }

    private suspend fun attempt(block: suspend () -> Unit): String? = try {
        block()
        null
    } catch (e: Exception) {
        if (!com.iambishistha.omanote.ui.components.isActionFailure(e)) throw e
        com.iambishistha.omanote.ui.components.friendlyError(e)
    }

    companion object {
        /** effectiveTodoFolders' stand-in when there are no folders yet. */
        const val OTHERS_PLACEHOLDER_ID = "__others__"
    }
}
