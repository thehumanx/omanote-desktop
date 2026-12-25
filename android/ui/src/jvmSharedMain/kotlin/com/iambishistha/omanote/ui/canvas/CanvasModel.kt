package com.iambishistha.omanote.ui.canvas

import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.DeleteOutcome
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.data.todo.TodoEdit
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.DayData
import com.iambishistha.omanote.domain.FeedItem
import com.iambishistha.omanote.domain.datesWithContent
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.domain.Greeting
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.domain.buildCanvasDayItems
import com.iambishistha.omanote.domain.daysAway
import com.iambishistha.omanote.domain.greetingFor
import com.iambishistha.omanote.domain.overdueTodos
import com.iambishistha.omanote.domain.parseVirtualOccurrenceId
import com.iambishistha.omanote.ui.todo.RescheduleTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import com.iambishistha.omanote.data.event.EventActions
import com.iambishistha.omanote.data.event.EventEdit
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.bookmark.BookmarkEdit
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.data.page.PageActions
import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.domain.selectContinueWritingPages
import com.iambishistha.omanote.domain.groupDayItems
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.DayGroup

/** What the canvas shows: everything CanvasScreen.tsx computes from state, for today. */
data class CanvasState(
    val todayKey: String,
    val greeting: Greeting,
    val overdue: List<Todo>,
    val daysAway: Int,
    val feed: List<FeedItem>,
    val loading: Boolean,
    /** The feed as the web draws it: folder tabs, runs of page cards, loose rows (groupDayItems). */
    val groups: List<DayGroup> = emptyList(),
    /** Every pinned page plus the three last edited (selectContinueWritingPages). */
    val continueWriting: List<Page> = emptyList(),
    /** For the bookmark editor's category choice. */
    val bookmarkCategories: List<BookmarkCategory> = emptyList(),
    /** The day the canvas shows: today unless a past day was picked. */
    val dateKey: String = todayKey,
    /** The viewed day's counts, for the line under the date. */
    val dayCounts: DayCounts = DayCounts(0, 0, 0, 0),
    /** Days that have anything on them: the date picker's dots. */
    val datesWithContent: Set<String> = emptySet(),
    /** How much each day holds, for the day jump's shading. */
    val dayActivity: Map<String, Int> = emptyMap(),
    /** The first day the picker offers. */
    val earliestKey: String = todayKey,
)

data class DayCounts(val todos: Int, val notes: Int, val bookmarks: Int, val events: Int, val files: Int = 0)

private data class Folders(val todo: List<TodoFolder>, val note: List<NoteFolder>, val categories: Map<String, BookmarkCategory>)

/** After ticking or moving overdue todos: the transient line that replaces the empty section. */
data class OverdueRecentAction(val kind: String, val count: Int)

/** A delete that needs "this day, this and future, or all" first. */
data class RecurringDeletePrompt(val masterId: String, val occurrenceDateKey: String, val title: String)

class CanvasModel(
    repos: Repositories,
    private val actions: TodoActions,
    private val clock: Clock,
    todayKey: StateFlow<String>,
    private val scope: CoroutineScope,
    private val firstVisit: Boolean,
    /** A write the rules refused: shown as a toast, and nothing was changed (spec: Error handling). */
    private val onError: (String) -> Unit = {},
    /** Re-reads the clock (the greeting's time of day, the week card) while the app stays open. */
    timeTicks: Flow<Unit> = emptyFlow(),
    private val noteActions: NoteActions? = null,
    private val pageActions: PageActions? = null,
    private val bookmarkActions: BookmarkActions? = null,
    private val eventActions: EventActions? = null,
    /**
     * Where the day is worked out from the data: off the UI thread in the app, where a day of a few
     * hundred artifacts took up to 460 ms. Left empty (the caller's thread) in tests.
     */
    work: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext,
    val noteEdits: com.iambishistha.omanote.ui.notes.NoteEdits = com.iambishistha.omanote.ui.notes.NoteEdits(noteActions, scope, onError),
) {
    private fun act(block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: Exception) {
            if (!com.iambishistha.omanote.ui.components.isActionFailure(e)) throw e
            onError(com.iambishistha.omanote.ui.components.friendlyError(e))
        }
    }

    private val data = combine(
        repos.todos.observeLive().onEach { com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-data-todos") },
        repos.notes.observeLive().onEach { com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-data-notes") },
        repos.bookmarks.observeLive().onEach { com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-data-bookmarks") },
        repos.events.observeLive().onEach { com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-data-events") },
        combine(repos.pages.observeLive().onEach { com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-data-pages") }, repos.files.observeLive(), ::Pair),
    ) { todos, notes, bookmarks, events, (pages, files) -> DayData(todos, notes, bookmarks, events, pages, files) }

    private val folders = combine(repos.todoFolders.observeLive(), repos.noteFolders.observeLive(), repos.bookmarkCategories.observeLive()) { t, n, b ->
        Folders(t, n, b.associateBy { it.id })
    }

    private val todayFlow = todayKey
    private val _viewedDay = MutableStateFlow<String?>(null)

    /** The picked past day, or null to follow today (and the next today after midnight). */
    val viewedDay: StateFlow<String?> = _viewedDay

    /** Shows [dateKey]'s canvas; today (or later) means "follow today". */
    fun selectDay(dateKey: String) {
        _viewedDay.value = if (dateKey >= todayFlow.value) null else dateKey
    }

    fun goToday() { _viewedDay.value = null }

    /** One day back (-1) or forward (+1), never past today. */
    fun stepDay(delta: Int) {
        val from = _viewedDay.value ?: todayFlow.value
        selectDay(toDateKey(fromDateKey(from).plusDays(delta.toLong())))
    }

    /** For a todo opened away from the canvas (in a tag). */
    val todoFolders = repos.todoFolders.observeLive()

    val state: StateFlow<CanvasState> = combine(data, folders, todayKey, _viewedDay, timeTicks.onStart { emit(Unit) }) { d, f, today, viewed, _ -> com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-compute-start"); compute(d, today, f, viewed).also { if (!it.loading) com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-computed") } }
        .flowOn(work)
        .stateIn(scope, SharingStarted.Eagerly, compute(null, todayKey.value))

    val recentOverdueAction = MutableStateFlow<OverdueRecentAction?>(null)
    val recurringDelete = MutableStateFlow<RecurringDeletePrompt?>(null)
    val editing = MutableStateFlow<Todo?>(null)

    private fun compute(d: DayData?, today: String, f: Folders? = null, viewed: String? = null): CanvasState {
        val day = viewed?.takeIf { it < today } ?: today
        val isToday = day == today
        val local = Instant.ofEpochMilli(clock.now()).atZone(clock.zone).toLocalDateTime()
        val greeting = greetingFor(local, firstVisit)
        if (d == null) return CanvasState(today, greeting, emptyList(), 0, emptyList(), loading = true, dateKey = day)
        val feed = buildCanvasDayItems(d, day, today)
        val withContent = datesWithContent(d, false)
        return CanvasState(
            todayKey = today,
            greeting = greeting,
            overdue = if (isToday) overdueTodos(d.todos, today) else emptyList(),
            daysAway = if (isToday) daysAway(d, today) else 0,
            feed = feed,
            groups = f?.let { groupDayItems(feed, it.note, it.todo, it.categories) } ?: emptyList(),
            continueWriting = if (isToday) selectContinueWritingPages(d.pages, today) else emptyList(),
            dateKey = day,
            dayCounts = DayCounts(
                todos = feed.count { it is FeedItem.TodoItem },
                notes = feed.count { it is FeedItem.NoteItem },
                bookmarks = feed.count { it is FeedItem.BookmarkItem },
                events = feed.count { it is FeedItem.EventItem },
                files = feed.sumOf { (it as? FeedItem.FileSendItem)?.send?.files?.size ?: 0 },
            ),
            datesWithContent = withContent,
            dayActivity = com.iambishistha.omanote.domain.contentCountsByDay(d),
            earliestKey = (withContent.minOrNull() ?: today).let { if (it < today) it else today },
            bookmarkCategories = f?.categories?.values?.toList().orEmpty(),
            loading = false,
        )
    }

    fun toggle(todo: Todo) = act { actions.toggle(todo.id) }

    fun deleteNote(note: Note, onDeleted: (String, () -> Unit) -> Unit) = act {
        val notes = noteActions ?: return@act
        notes.delete(note.id)
        onDeleted(note.title ?: note.body) { act { notes.restore(note.id) } }
    }

    /** The event drawer's save: label, the time on the event's own day, notes. */
    fun saveEvent(event: EventEntry, label: String, time: String, notes: String?) = act {
        val events = eventActions ?: return@act
        val day = Instant.ofEpochMilli(event.loggedAt).atZone(clock.zone).toLocalDate()
        val at = com.iambishistha.omanote.domain.parseEventTime(time)?.let { day.atTime(it).atZone(clock.zone).toInstant().toEpochMilli() } ?: event.loggedAt
        events.update(event.id, EventEdit(label.trim(), at, notes?.trim()?.ifEmpty { null }))
    }

    fun deleteEvent(event: EventEntry, onDeleted: (String, () -> Unit) -> Unit) = act {
        val events = eventActions ?: return@act
        events.delete(event.id)
        onDeleted(event.label) { act { events.restore(event.id) } }
    }

        fun saveBookmark(bookmark: Bookmark, url: String, categoryId: String) = act { bookmarkActions?.update(bookmark.id, BookmarkEdit(url.trim(), categoryId)) }

    fun deleteBookmark(bookmark: Bookmark, onDeleted: (String, () -> Unit) -> Unit) = act {
        val bookmarks = bookmarkActions ?: return@act
        bookmarks.delete(bookmark.id)
        onDeleted(bookmark.title.ifBlank { bookmark.url }) { act { bookmarks.restore(bookmark.id) } }
    }

        fun setPageFlags(id: String, pinned: Boolean? = null, hidden: Boolean? = null) = act { pageActions?.setFlags(id, pinned, hidden) }

    fun deletePage(page: Page, onDeleted: (String, () -> Unit) -> Unit) = act {
        val pages = pageActions ?: return@act
        pages.delete(page.id)
        onDeleted(page.title?.takeIf { it.isNotBlank() } ?: "Untitled page") { act { pages.restore(page.id) } }
    }


    /** Overdue todos are always open, so a tick there always means "cleared one". */
    fun toggleOverdue(todo: Todo) {
        toggle(todo)
        recentOverdueAction.value = recentOverdueAction.value.let { if (it?.kind == "completed") it.copy(count = it.count + 1) else OverdueRecentAction("completed", 1) }
    }

    fun reschedule(todo: Todo, target: RescheduleTarget) = act {
        val today = state.value.todayKey
        val due = if (target == RescheduleTarget.NextWeek) addDaysToDateKey(today, 7) else today
        actions.update(todo.id, TodoEdit(todo.title, due, todo.dueTime, todo.folderId, null))
        recentOverdueAction.value = recentOverdueAction.value.let { if (it?.kind == "bumped") it.copy(count = it.count + 1) else OverdueRecentAction("bumped", 1) }
    }

    /** The Overdue sheet's "Move all to today": a series' missed day can't move on its own, so those stay. */
    fun moveAllOverdueToToday(todos: List<Todo>) = act {
        val today = state.value.todayKey
        val movable = todos.filter { it.recurrence == null }
        for (todo in movable) actions.update(todo.id, TodoEdit(todo.title, today, todo.dueTime, todo.folderId, null))
        if (movable.isNotEmpty()) recentOverdueAction.value = recentOverdueAction.value.let { if (it?.kind == "bumped") it.copy(count = it.count + movable.size) else OverdueRecentAction("bumped", movable.size) }
    }

    /** The Overdue sheet's "Tick all". */
    fun tickAllOverdue(todos: List<Todo>) = act {
        for (todo in todos) actions.toggle(todo.id)
        if (todos.isNotEmpty()) recentOverdueAction.value = recentOverdueAction.value.let { if (it?.kind == "completed") it.copy(count = it.count + todos.size) else OverdueRecentAction("completed", todos.size) }
    }

    /** Deletes, or for a series asks for the scope first. Calls `onDeleted` with an undo for the toast. */
    fun delete(todo: Todo, onAsk: (RecurringDeletePrompt) -> Unit = { recurringDelete.value = it }, onDeleted: (title: String, undo: () -> Unit) -> Unit) = act {
        when (val outcome = actions.delete(todo.id)) {
            is DeleteOutcome.Deleted -> onDeleted(todo.title) { act { actions.restore(outcome.todoId) } }
            is DeleteOutcome.NeedsScope -> onAsk(RecurringDeletePrompt(outcome.masterId, outcome.occurrenceDateKey, outcome.title))
        }
    }

    /** [onDeleted] gets the title and an undo, as [delete]'s does. */
    fun deleteScope(choice: String, prompt: RecurringDeletePrompt? = recurringDelete.value, onDeleted: (String, () -> Unit) -> Unit) = act {
        prompt ?: return@act
        recurringDelete.value = null
        val before = actions.todo(prompt.masterId) ?: return@act
        when (choice) {
            "day" -> actions.deleteOccurrence(prompt.masterId, prompt.occurrenceDateKey)
            "future" -> actions.truncateSeries(prompt.masterId, prompt.occurrenceDateKey)
            else -> actions.deleteSeries(prompt.masterId)
        }
        onDeleted(prompt.title) { act { actions.undoSeriesDelete(before) } }
    }

    /** The real row: a virtual occurrence's is its series'. */
    suspend fun todoFor(id: String): Todo? = actions.todo(parseVirtualOccurrenceId(id)?.first ?: id)

    /** Opens the editor on the real row: a virtual occurrence edits its series. */
    fun openEditor(todo: Todo) = openEditorById(todo.id)

    /** Opens the editor on the real row (a virtual occurrence edits its series); also used by a reminder notification's tap. */
    /** The hour now, on this canvas's clock (the slip's greeting follows it). */
    fun hourNow(): Int = Instant.ofEpochMilli(clock.now()).atZone(clock.zone).hour

    /** The item a search wants brought into view on the canvas, if any. */
    val reveal = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private var revealFallback: (() -> Unit)? = null

    /** Scrolls the canvas to [id] and makes it glow; [orElse] runs if it isn't on the day shown. */
    fun revealItem(id: String, orElse: () -> Unit = {}) {
        revealFallback = orElse
        reveal.value = id
    }

    /** The canvas finished looking for the item: [found] or not. */
    fun revealDone(found: Boolean) {
        val fallback = revealFallback
        revealFallback = null
        reveal.value = null
        if (!found) fallback?.invoke()
    }

    fun openEditorById(id: String) = act {
        editing.value = actions.todo(parseVirtualOccurrenceId(id)?.first ?: id)
    }

    fun save(id: String, edit: TodoEdit) = act {
        editing.value = null
        actions.update(id, edit)
    }

    fun toggleFromEditor(todo: Todo) = act {
        editing.value = null
        actions.toggle(todo.id)
    }
}
