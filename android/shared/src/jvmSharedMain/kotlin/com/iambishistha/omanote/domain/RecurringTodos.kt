package com.iambishistha.omanote.domain

import java.time.LocalDate
import java.time.ZoneId

/**
 * Port of packages/shared/src/recurring-todos.ts: expanding recurring series into per-day
 * occurrences. A series is one master todo with `recurrence`; completing an occurrence
 * materializes a done clone (`recurringSourceId` -> master).
 */
enum class OccurrenceState(val wire: String) { LIVE("live"), MISSED("missed"), UPCOMING("upcoming") }

enum class TodoListBucket(val wire: String) { TODAY("today"), OVERDUE("overdue"), UPCOMING("upcoming"), COMPLETED("completed") }

/** A virtual occurrence: the master with id, dates and status set for one day. */
data class TodoOccurrence(val todo: Todo, val state: OccurrenceState)

private const val VIRTUAL_ID_SEPARATOR = "::"
private val DATE_KEY = Regex("""^\d{4}-\d{2}-\d{2}$""")

fun listVirtualOccurrencesForDates(todos: List<Todo>, dateKeys: List<String>, todayKey: String): List<TodoOccurrence> {
    val completionIndex = buildRecurringCompletionIndex(todos)
    val result = mutableListOf<TodoOccurrence>()
    for (todo in todos) {
        if (todo.recurrence == null || todo.deletedAt != null) continue
        val completed = completionIndex[todo.id]
        for (dateKey in dateKeys) getVirtualOccurrenceForDate(todo, completed, dateKey, todayKey)?.let { result += it }
    }
    return result
}

fun makeVirtualOccurrenceId(masterId: String, dateKey: String): String = "$masterId$VIRTUAL_ID_SEPARATOR$dateKey"

fun parseVirtualOccurrenceId(id: String): Pair<String, String>? {
    val index = id.indexOf(VIRTUAL_ID_SEPARATOR)
    if (index == -1) return null
    val masterId = id.substring(0, index)
    val dateKey = id.substring(index + VIRTUAL_ID_SEPARATOR.length)
    if (masterId.isEmpty() || !DATE_KEY.matches(dateKey)) return null
    return masterId to dateKey
}

fun isRecurringMaster(todo: Todo): Boolean = todo.recurrence != null

fun isRecurringCompletion(todo: Todo): Boolean = todo.recurringSourceId != null

fun buildRecurringCompletionIndex(todos: List<Todo>): Map<String, Set<String>> {
    val index = mutableMapOf<String, MutableSet<String>>()
    for (todo in todos) {
        val source = todo.recurringSourceId ?: continue
        if (todo.deletedAt != null || todo.dueDateKey == null) continue
        index.getOrPut(source) { mutableSetOf() } += todo.dueDateKey
    }
    return index
}

fun getLiveOccurrenceDateKey(master: Todo, todayKey: String): String? {
    val rule = master.recurrence ?: return null
    return previousOccurrenceOnOrBefore(rule, todayKey) ?: nextOccurrenceOnOrAfter(rule, todayKey)
}

fun getSeriesListBucket(master: Todo, now: Long, zone: ZoneId): TodoListBucket? {
    if (master.recurrence == null || master.deletedAt != null || master.status != "open" || master.dueDateKey == null) return null
    val todayKey = toDateKey(now, zone)
    if (master.dueDateKey > todayKey) return TodoListBucket.UPCOMING
    val dueTime = master.dueTime ?: return TodoListBucket.TODAY
    val (hour, minute) = dueTime.split(":").map { it.toInt() }
    val dueAt = LocalDate.parse(master.dueDateKey).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    return if (now < dueAt) TodoListBucket.TODAY else TodoListBucket.OVERDUE
}

fun isClosedSeriesMaster(todo: Todo): Boolean = todo.recurrence != null && todo.status == "done"

fun getOccurrenceStateForDate(master: Todo, dateKey: String, todayKey: String): OccurrenceState {
    if (dateKey > todayKey) return OccurrenceState.UPCOMING
    val liveKey = previousOccurrenceOnOrBefore(master.recurrence!!, todayKey)
    return if (dateKey == liveKey && master.status == "open") OccurrenceState.LIVE else OccurrenceState.MISSED
}

fun getVirtualOccurrenceForDate(master: Todo, completedDates: Set<String>?, dateKey: String, todayKey: String): TodoOccurrence? {
    val rule = master.recurrence ?: return null
    if (master.deletedAt != null || master.status == "done") return null
    if (!occursOnDateKey(rule, dateKey)) return null
    if (completedDates?.contains(dateKey) == true) return null
    return TodoOccurrence(
        master.copy(id = makeVirtualOccurrenceId(master.id, dateKey), createdDateKey = dateKey, dueDateKey = dateKey, status = "open", completedAt = null),
        getOccurrenceStateForDate(master, dateKey, todayKey),
    )
}

fun getOverdueOccurrence(master: Todo, completedDates: Set<String>?, todayKey: String): TodoOccurrence? {
    val rule = master.recurrence ?: return null
    if (master.deletedAt != null || master.status != "open") return null
    val latest = previousOccurrenceOnOrBefore(rule, todayKey) ?: return null
    if (latest >= todayKey || latest < master.createdDateKey) return null
    if (previousOccurrenceOnOrBefore(rule.copy(exceptions = null), todayKey) != latest) return null
    return getVirtualOccurrenceForDate(master, completedDates, latest, todayKey)
}

fun getSeriesStartPreview(master: Todo, dateKey: String): Todo? {
    val rule = master.recurrence ?: return null
    if (master.deletedAt != null || master.status != "open") return null
    if (dateKey != master.createdDateKey) return null
    if (previousOccurrenceOnOrBefore(rule, dateKey) != null) return null
    return nextOccurrenceOnOrAfter(rule, dateKey)?.let { master.copy(dueDateKey = it) }
}
