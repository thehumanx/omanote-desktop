package com.iambishistha.omanote.data.practice

import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.event.EventActions
import com.iambishistha.omanote.data.event.NewEvent
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.data.page.PageActions
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.data.todo.ReminderSync
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.ui.canvas.CanvasModel
import com.iambishistha.omanote.ui.composer.ComposerModel
import com.iambishistha.omanote.ui.tour.TourEvent
import com.iambishistha.omanote.ui.tour.TourRunner
import com.iambishistha.omanote.ui.tour.TourTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

const val PRACTICE_NOTE_FOLDER = "First Notes"

/** Practice never schedules a reminder: a "tomorrow 6pm" typed in the tour must not notify. */
object NoReminders : ReminderSync {
    override suspend fun sync(todoIds: Collection<String>) = Unit
}

/**
 * The walkthrough's practice canvas (spec 2026-11-17-android-walkthrough-design, "Practice data,
 * kept apart"): its own in-memory database, actions, canvas model and composer, none of which can
 * reach the real data, the real composer draft or the alarm manager. No images or link previews are
 * wired at all. It reports what the person does to [tour] (a save, a tick, another day) and is
 * thrown away by [close].
 */
class PracticeSession(
    /** A fresh in-memory database, thrown away with the session. */
    val db: OmanoteDb,
    private val clock: Clock,
    private val todayKey: StateFlow<String>,
    parentScope: CoroutineScope,
    private val tour: TourRunner,
) : AutoCloseable {
    val repos = Repositories(db, clock)
    // A write cut short by close() (the tour ended mid-seed) must not take the app down.
    private val scope = parentScope + SupervisorJob(parentScope.coroutineContext[Job]) + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }

    val todoActions = TodoActions(db, repos, clock, NoReminders)
    val noteActions = NoteActions(db, repos, clock)
    val bookmarkActions = BookmarkActions(db, repos, clock)
    val eventActions = EventActions(db, repos, clock)
    private val pageActions = PageActions(db, repos, clock, todoActions)

    val canvasModel = CanvasModel(repos, todoActions, clock, todayKey, scope, firstVisit = false, noteActions = noteActions, pageActions = pageActions, bookmarkActions = bookmarkActions, eventActions = eventActions)

    /** No draft store: nothing typed in practice survives the tour or touches the real draft. */
    val composerModel = ComposerModel(todoActions, clock, noteActions, eventActions, bookmarkActions, drafts = null).apply {
        // A practice note lands in a named folder, not "No folder".
        noteFolderText = PRACTICE_NOTE_FOLDER
    }

    private val _targets = MutableStateFlow<Map<String, TourTarget>>(emptyMap())
    /** The seeded todos that are a step's target, by id. */
    val targets: StateFlow<Map<String, TourTarget>> = _targets

    /** Seeds on the session's own scope, so ending the tour cancels it rather than racing it. */
    fun start(): Job = scope.launch { seed() }

    /** Writes the practice items, then starts reporting what the person does. */
    suspend fun seed() {
        val today = todayKey.value
        val yesterday = addDaysToDateKey(today, -1)
        val call = todoActions.create(NewTodo("Pay bill", today))
        val books = todoActions.create(NewTodo("Return library books", today))
        val plants = todoActions.create(NewTodo("Water the plants", today))
        noteActions.create(NewNote("Ideas for the weekend trip", yesterday))
        val noon = fromDateKey(yesterday).atTime(12, 0).atZone(clock.zone).toInstant().toEpochMilli()
        eventActions.create(NewEvent("Coffee with Sam", yesterday, loggedAt = noon))
        _targets.value = mapOf(call.id to TourTarget.TICK, books.id to TourTarget.SWIPE, plants.id to TourTarget.HOLD)
        watch()
    }

    /** Baselines are read before watching starts, so a change made right after [seed] still counts as a rise. */
    private suspend fun watch() {
        val live = combine(repos.todos.observeLive(), repos.notes.observeLive(), repos.bookmarks.observeLive(), repos.events.observeLive()) { t, n, b, e -> t.size + n.size + b.size + e.size }
        val ticked = repos.todos.observeLive().map { list -> list.count { it.completedAt != null } }
        val liveFrom = live.first()
        val tickedFrom = ticked.first()
        scope.launch { live.risesFrom(liveFrom) { tour.report(TourEvent.ItemSaved) } }
        scope.launch { ticked.risesFrom(tickedFrom) { tour.report(TourEvent.TodoTicked) } }
        scope.launch {
            combine(canvasModel.state, todayKey) { s, today -> s.dateKey != today }.distinctUntilChanged().collect { away -> if (away) tour.report(TourEvent.DayChanged) }
        }
    }

    /** Calls [onRise] each time this count goes above the last one seen, starting from [start]. */
    private suspend fun Flow<Int>.risesFrom(start: Int, onRise: () -> Unit) {
        var last = start
        collect { n -> if (n > last) onRise(); last = n }
    }

    /**
     * The database closes once the work on it has ended, at once if there's none: a write caught
     * half-way by the cancel would open it again, and leave it open until the app quits.
     */
    override fun close() {
        scope.coroutineContext[Job]!!.invokeOnCompletion { db.close() }
        scope.cancel()
    }
}
