package com.iambishistha.omanote.ui.events

import com.iambishistha.omanote.data.event.EventActions
import com.iambishistha.omanote.data.event.EventEdit
import com.iambishistha.omanote.data.event.NewEvent
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.domain.listVirtualOccurrencesForDates
import com.iambishistha.omanote.domain.matchesQuery
import com.iambishistha.omanote.domain.normalizeSearchQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

/** The mobile Events tab's two views: the calendar (an agenda on a phone) and the timeline. */
enum class EventView { AGENDA, TIMELINE }

/** AGENDA_DAY_COUNT: the agenda scrolls this many days forward from today. */
const val AGENDA_DAY_COUNT = 60

/** A timed agenda row: an event, or a todo with a due time. */
data class AgendaEntry(val title: String, val timeLabel: String, val startMinutes: Int, val event: EventEntry? = null, val todo: Todo? = null)

data class AgendaDay(val dateKey: String, val allDayTodos: List<Todo>, val timed: List<AgendaEntry>)

data class EventsState(val agenda: List<AgendaDay>, val timeline: List<Pair<String, List<EventEntry>>>, val todayKey: String, val loading: Boolean)

class EventsModel(
    repos: Repositories,
    private val events: EventActions,
    private val todos: TodoActions,
    private val clock: Clock,
    todayKey: StateFlow<String>,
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

    /** The calendar is the default, as the web's EVENT_VIEW_KEY; plan 8 persists the choice. */
    val view = MutableStateFlow(EventView.AGENDA)
    val search = MutableStateFlow("")

    /** Which week is on screen, counted from today's. */
    val weekOffset = MutableStateFlow(0)

    /** The seven days (a computer). Worked out only while they're being looked at. */
    val week: StateFlow<Week?> = combine(repos.events.observeLive(), repos.todos.observeLive(), repos.todoFolders.observeLive(), repos.calendarLinks.observeLive(), combine(todayKey, weekOffset, ::Pair)) { allEvents, allTodos, folders, links, (today, offset) ->
        buildWeek(weekDates(today, offset), today, offset, allTodos, allEvents, folders, links, clock.zone)
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val state: StateFlow<EventsState> = combine(repos.events.observeLive(), repos.todos.observeLive(), todayKey, search) { allEvents, allTodos, today, rawSearch ->
        val zone = clock.zone
        val active = allEvents.filter { it.deletedAt == null }
        val query = normalizeSearchQuery(rawSearch)
        val timelineEvents = if (query == null) active else active.filter { matchesQuery(query, it.label, it.notes) }

        // Timeline: today always, then past days with events, newest first.
        val byDay = timelineEvents.groupBy { it.createdDateKey }
        val timeline = (listOf(today) + byDay.keys.filter { it < today }.sortedDescending())
            .map { day -> day to byDay[day].orEmpty().sortedByDescending { it.loggedAt } }

        // Agenda: the next 60 days, each with its all-day todos and timed entries; today always listed.
        val days = (0 until AGENDA_DAY_COUNT).map { addDaysToDateKey(today, it) }
        val daySet = days.toSet()
        // A page's own todos stay in the page.
        val outsidePages = allTodos.filter { it.pageId == null }
        val scheduled = outsidePages.filter { it.deletedAt == null && it.dueDateKey != null && it.recurrence == null } +
            listVirtualOccurrencesForDates(outsidePages, days, today).map { it.todo }
        val allDay = scheduled.filter { it.dueTime == null && it.dueDateKey in daySet }.groupBy { it.dueDateKey!! }
        val timed = mutableMapOf<String, MutableList<AgendaEntry>>()
        for (e in active) {
            if (e.createdDateKey !in daySet) continue
            val t = Instant.ofEpochMilli(e.loggedAt).atZone(zone)
            timed.getOrPut(e.createdDateKey) { mutableListOf() } += AgendaEntry(e.label, formatEventTime(e.loggedAt, zone), t.hour * 60 + t.minute, event = e)
        }
        for (t in scheduled) {
            val due = t.dueDateKey ?: continue
            val time = t.dueTime ?: continue
            if (due !in daySet) continue
            val (h, m) = time.split(":").map { it.toIntOrNull() ?: 0 }
            timed.getOrPut(due) { mutableListOf() } += AgendaEntry(t.title, formatTodoDueTime(time), h * 60 + m, todo = t)
        }
        val agenda = days.map { day -> AgendaDay(day, allDay[day].orEmpty(), timed[day].orEmpty().sortedBy { it.startMinutes }) }
            .filter { it.dateKey == today || it.allDayTodos.isNotEmpty() || it.timed.isNotEmpty() }
        EventsState(agenda, timeline, today, loading = false)
    }.stateIn(scope, SharingStarted.Eagerly, EventsState(emptyList(), emptyList(), todayKey.value, loading = true))

    fun toggleTodo(todo: Todo) = act { todos.toggle(todo.id) }

    /** The editor's save: label, the time on the event's own day, and notes. */
    fun save(event: EventEntry, label: String, time: String, notes: String?) = act {
        val day = Instant.ofEpochMilli(event.loggedAt).atZone(clock.zone).toLocalDate()
        events.update(event.id, EventEdit(label.trim(), atTime(day, time) ?: event.loggedAt, notes?.trim()?.ifEmpty { null }))
    }

    fun delete(event: EventEntry, onDeleted: (String, () -> Unit) -> Unit) = act {
        events.delete(event.id)
        onDeleted(event.label) { act { events.restore(event.id) } }
    }

    private fun atTime(day: LocalDate, time: String): Long? =
        com.iambishistha.omanote.domain.parseEventTime(time)?.let { day.atTime(it).atZone(clock.zone).toInstant().toEpochMilli() }
}
