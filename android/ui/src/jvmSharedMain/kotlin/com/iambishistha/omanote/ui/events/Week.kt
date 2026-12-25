package com.iambishistha.omanote.ui.events

import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.OccurrenceState
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.domain.listVirtualOccurrencesForDates
import com.iambishistha.omanote.domain.parseVirtualOccurrenceId
import com.iambishistha.omanote.domain.todoFolderKey
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/** A day has this many minutes on the grid, whatever the clocks do: hours are where the wall clock says. */
const val DAY_MINUTES = 24 * 60

/** What something without a length takes on the grid: one line of text. Also what "at the same time" is measured by. */
const val SHORT_MINUTES = 30

/**
 * One thing on one day of the week. [start]: minutes from midnight. [minutes]: how long it lasts,
 * or 0 when nobody said (a todo has only a time). Side by side with others, it's in [lane] of [lanes].
 */
data class WeekItem(
    val key: String,
    val title: String,
    val start: Int = 0,
    val minutes: Int = 0,
    val color: String? = null,
    val todo: Todo? = null,
    val event: EventEntry? = null,
    val lane: Int = 0,
    val lanes: Int = 1,
) {
    val done: Boolean get() = todo?.status == "done"
    val end: Int get() = start + maxOf(minutes, SHORT_MINUTES)
}

data class WeekDay(val dateKey: String, val allDay: List<WeekItem> = emptyList(), val timed: List<WeekItem> = emptyList())

/** The seven days on screen; [offset] weeks from today's. */
data class Week(val days: List<WeekDay>, val todayKey: String, val offset: Int)

/** The days of the week [offset] weeks from [todayKey]'s, from the day the computer's region starts a week on. */
fun weekDates(todayKey: String, offset: Int, firstDay: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek): List<String> {
    val first = LocalDate.parse(todayKey).with(TemporalAdjusters.previousOrSame(firstDay)).plusWeeks(offset.toLong())
    return (0L..6L).map { first.plusDays(it).toString() }
}

/** What's on [dates]: todos with a day, meetings for as long as they last, and logged events. */
fun buildWeek(dates: List<String>, todayKey: String, offset: Int, todos: List<Todo>, events: List<EventEntry>, folders: List<TodoFolder>, links: List<CalendarLink>, zone: ZoneId): Week {
    // How long each meeting lasts, by its todo.
    val lengths = links.filter { it.itemKind == "todo" && it.fromGoogle && it.deletedAt == null && it.minutes > 0 }.associate { it.itemId to it.minutes }
    fun lengthOf(todo: Todo) = lengths[parseVirtualOccurrenceId(todo.id)?.first ?: todo.id] ?: todo.recurringSourceId?.let { lengths[it] } ?: 0

    // A page's own todos stay in the page.
    val outside = todos.filter { it.pageId == null && it.deletedAt == null }
    // Something that started before the week can still be going on in it.
    val before = lengths.values.maxOrNull()?.let { (it / DAY_MINUTES + 1).coerceAtMost(31) } ?: 0
    val lookAt = (before downTo 1).map { addDaysToDateKey(dates.first(), -it) } + dates
    val inView = lookAt.toSet()
    val shown = outside.filter { it.recurrence == null && it.dueDateKey in inView } +
        // A repeat's past days show only where they were ticked, or while the last one still waits.
        listVirtualOccurrencesForDates(outside, lookAt, todayKey).filter { it.state != OccurrenceState.MISSED }.map { it.todo }

    val folderOf = todoFolderKey(folders)
    val colors = folders.associate { it.id to it.color }
    val allDay = dates.associateWith { mutableListOf<WeekItem>() }
    val timed = dates.associateWith { mutableListOf<WeekItem>() }

    for (todo in shown) {
        val day = todo.dueDateKey ?: continue
        val length = lengthOf(todo)
        val item = WeekItem(todo.id, todo.title, color = colors[folderOf(todo)], todo = todo)
        val time = todo.dueTime?.let(::minutesOf)
        if (time == null) {
            val days = ((length + DAY_MINUTES - 1) / DAY_MINUTES).coerceAtLeast(1)
            for (i in 0 until days) addDaysToDateKey(day, i).let { d -> allDay[d]?.add(item.copy(key = "${todo.id}@$d")) }
            continue
        }
        // A meeting past midnight goes on at the top of the next day.
        var start: Int = time
        var left = length
        var d = day
        do {
            val here = minOf(left, DAY_MINUTES - start)
            timed[d]?.add(item.copy(key = "${todo.id}@$d", start = start, minutes = here))
            left -= here
            start = 0
            d = addDaysToDateKey(d, 1)
        } while (left > 0)
    }

    // A ticked todo with a day is already there, ticked: its log would say it twice.
    val dated = outside.filter { it.dueDateKey != null }.mapTo(mutableSetOf()) { it.id }
    for (e in events) {
        if (e.deletedAt != null || e.sourceTodoId in dated) continue
        val at = Instant.ofEpochMilli(e.loggedAt).atZone(zone)
        timed[e.createdDateKey]?.add(WeekItem("event-${e.id}", e.label, start = at.hour * 60 + at.minute, event = e))
    }
    return Week(dates.map { d -> WeekDay(d, allDay.getValue(d).sortedBy { it.done }, sideBySide(timed.getValue(d))) }, todayKey, offset)
}

private fun minutesOf(time: String): Int? = time.split(":").mapNotNull { it.toIntOrNull() }.takeIf { it.size >= 2 }?.let { (h, m) -> (h * 60 + m).takeIf { it in 0 until DAY_MINUTES } }

/** Puts what overlaps next to each other: each takes the first lane that's free, and a run of overlapping things shares one width. */
internal fun sideBySide(items: List<WeekItem>): List<WeekItem> {
    val out = mutableListOf<WeekItem>()
    val run = mutableListOf<WeekItem>()
    val laneEnds = mutableListOf<Int>()
    fun close() {
        out += run.map { it.copy(lanes = laneEnds.size) }
        run.clear()
        laneEnds.clear()
    }
    for (item in items.sortedWith(compareBy<WeekItem> { it.start }.thenByDescending { it.end }.thenBy { it.key })) {
        if (laneEnds.isNotEmpty() && laneEnds.all { it <= item.start }) close()
        val lane = laneEnds.indexOfFirst { it <= item.start }.let { if (it >= 0) it else laneEnds.size }
        if (lane == laneEnds.size) laneEnds += item.end else laneEnds[lane] = item.end
        run += item.copy(lane = lane)
    }
    close()
    return out
}

private val MONTH_DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US)

/** "Dec 20 – 26, 2026", "Dec 27, 2026 – Jan 2, 2027". */
fun weekLabel(first: String, last: String): String {
    val a = LocalDate.parse(first)
    val b = LocalDate.parse(last)
    return when {
        a.year != b.year -> "${MONTH_DAY.format(a)}, ${a.year} – ${MONTH_DAY.format(b)}, ${b.year}"
        a.month != b.month -> "${MONTH_DAY.format(a)} – ${MONTH_DAY.format(b)}, ${b.year}"
        else -> "${MONTH_DAY.format(a)} – ${b.dayOfMonth}, ${b.year}"
    }
}

/** Minutes from midnight as "9AM", "2:30PM". */
fun formatMinutes(minutes: Int): String = formatTodoDueTime("%02d:%02d".format(minutes / 60 % 24, minutes % 60))
