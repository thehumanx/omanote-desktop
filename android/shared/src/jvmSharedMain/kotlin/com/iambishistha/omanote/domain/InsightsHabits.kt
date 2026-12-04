package com.iambishistha.omanote.domain

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The habit measures the Android Insights page adds beside [computeInsights] (spec:
 * docs/superpowers/specs/2026-11-15-android-insights-redesign-design.md). Android only; the web's
 * ported numbers stay in Insights.kt untouched.
 */

/** A series master repeats forever: never late, overdue, stale or backlog. Its occurrences are real todos. */
private val Todo.isMaster get() = recurrence != null

/**
 * How todos with a target date were finished in a period: early, on time, 1–2 days late ([late]),
 * 3+ days late ([later]); the median lateness in days (negative = early); open todos past their
 * target date now; and how the open count moved over the period (null for all time).
 */
data class FollowThrough(
    val early: Int,
    val onTime: Int,
    val late: Int,
    val later: Int,
    val medianLateDays: Int?,
    val overdueNow: Int,
    val backlogDelta: Int?,
)

val FollowThrough.withTarget: Int get() = early + onTime + late + later

fun followThrough(todos: List<Todo>, start: Long, now: Long, zone: ZoneId): FollowThrough {
    val live = todos.filter { it.deletedAt == null && !it.isMaster }
    val lateness = live
        .filter { it.dueDateKey != null && it.completedAt != null && it.completedAt in start..now }
        .map { ChronoUnit.DAYS.between(LocalDate.parse(it.dueDateKey), LocalDate.parse(toDateKey(it.completedAt!!, zone))).toInt() }
        .sorted()
    val median = when {
        lateness.isEmpty() -> null
        lateness.size % 2 == 1 -> lateness[lateness.size / 2]
        else -> jsRound((lateness[lateness.size / 2 - 1] + lateness[lateness.size / 2]) / 2.0).toInt()
    }
    val todayKey = toDateKey(now, zone)
    val overdue = live.count { it.status == "open" && it.dueDateKey != null && it.dueDateKey < todayKey }
    // Open at a moment: created by then, not finished by then, not deleted by then.
    fun openAt(t: Long) = todos.count { !it.isMaster && it.createdAt <= t && (it.completedAt == null || it.completedAt > t) && (it.deletedAt == null || it.deletedAt > t) }
    return FollowThrough(
        early = lateness.count { it < 0 },
        onTime = lateness.count { it == 0 },
        late = lateness.count { it in 1..2 },
        later = lateness.count { it >= 3 },
        medianLateDays = median,
        overdueNow = overdue,
        backlogDelta = if (start == 0L) null else openAt(now) - openAt(start),
    )
}

private fun Todo.finishedIn(start: Long, now: Long) = deletedAt == null && !isMaster && completedAt != null && completedAt in start..now

/** Todos finished in [start, now], by the local hour of finishing (24 entries). */
fun finishingHours(todos: List<Todo>, start: Long, now: Long, zone: ZoneId): List<Int> {
    val hours = IntArray(24)
    for (t in todos) if (t.finishedIn(start, now)) hours[java.time.Instant.ofEpochMilli(t.completedAt!!).atZone(zone).hour]++
    return hours.toList()
}

/** Todos finished in [start, now], by local weekday (7 entries, Monday = 0). */
fun finishingDays(todos: List<Todo>, start: Long, now: Long, zone: ZoneId): List<Int> {
    val days = IntArray(7)
    for (t in todos) if (t.finishedIn(start, now)) days[java.time.Instant.ofEpochMilli(t.completedAt!!).atZone(zone).dayOfWeek.value - 1]++
    return days.toList()
}

/**
 * The period in three figures and what the recap sentence needs: things captured (live rows of
 * every kind created in it), todos [created] and [done] in it, active days (history created or
 * completed, the heatmap's rule) out of [dayCount], and each figure's change since [previous].
 */
data class Recap(
    val captured: Int,
    val done: Int,
    val created: Int,
    val activeDays: Int,
    val dayCount: Int,
    val capturedDelta: Int?,
    val doneDelta: Int?,
    val activeDaysDelta: Int?,
)

fun recap(data: DayData, history: List<HistoryItem>, start: Long, previous: LongRange?, now: Long, zone: ZoneId, period: InsightsPeriod = InsightsPeriod.WEEK): Recap {
    // Captured counts by the day a thing belongs to (its canvas day), the rule the capture card
    // uses, so the two figures agree; the previous period also stops at its end.
    fun captured(r: LongRange): Int {
        val fromKey = if (r.first == 0L) "" else toDateKey(r.first, zone)
        fun inR(key: String, createdAt: Long) = key >= fromKey && createdAt <= r.last
        return data.todos.count { it.deletedAt == null && inR(it.createdDateKey, it.createdAt) } +
            data.notes.count { it.deletedAt == null && inR(it.createdDateKey, it.createdAt) } +
            data.bookmarks.count { it.deletedAt == null && inR(it.createdDateKey, it.createdAt) } +
            data.events.count { it.deletedAt == null && inR(it.createdDateKey, it.createdAt) }
    }
    fun done(r: LongRange) = data.todos.count { it.deletedAt == null && !it.isMaster && it.completedAt != null && it.completedAt in r }
    // Without any history (an import that brought none), the rows' own days stand in for it.
    val rowStamps: List<Long> by lazy {
        (data.todos.filter { it.deletedAt == null }.flatMap { listOfNotNull(it.createdAt, it.completedAt) } +
            data.notes.filter { it.deletedAt == null }.map { it.createdAt } +
            data.bookmarks.filter { it.deletedAt == null }.map { it.createdAt } +
            data.events.filter { it.deletedAt == null }.map { it.createdAt })
    }
    val activity: List<Long> = history.filter { it.action == "created" || it.action == "completed" }.map { it.timestamp }.ifEmpty { rowStamps }
    fun active(r: LongRange) = activity.filter { it in r }.map { toDateKey(it, zone) }.toSet().size
    val window = start..now
    val today = LocalDate.parse(toDateKey(now, zone))
    val dayCount = when {
        start == 0L -> activity.minOrNull()?.let { ChronoUnit.DAYS.between(LocalDate.parse(toDateKey(it, zone)), today).toInt() + 1 } ?: 0
        period == InsightsPeriod.MONTH -> LocalDate.parse(toDateKey(start, zone)).lengthOfMonth()
        else -> 7
    }
    return Recap(
        captured = captured(window),
        done = done(window),
        created = data.todos.count { it.deletedAt == null && !it.isMaster && it.createdAt in window },
        activeDays = active(window),
        dayCount = dayCount,
        capturedDelta = previous?.let { captured(window) - captured(it) },
        doneDelta = previous?.let { done(window) - done(it) },
        activeDaysDelta = previous?.let { active(window) - active(it) },
    )
}

enum class ResurfaceKind { TODO, NOTE, BOOKMARK, EVENT }

/** Something to bring back: what it is, where it lives (its day), and how old it is ("1 year ago", "40 days"). */
data class ResurfaceItem(val kind: ResurfaceKind, val id: String, val title: String, val dateKey: String, val ageLabel: String)

/** What was captured a month and a year ago today, and the todos that have gone stale. */
data class Resurface(val onThisDay: List<ResurfaceItem>, val staleCount: Int, val stale: List<ResurfaceItem>)

private const val STALE_DAYS = 30L
private const val RESURFACE_ROWS = 3
private const val TITLE_MAX = 80

private fun noteTitle(n: Note): String =
    (n.title?.takeIf { it.isNotBlank() } ?: n.body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: "").take(TITLE_MAX)

/** Page checklist items and page bookmarks live inside their page, not on a day's canvas, so they aren't brought back here. */
fun resurface(data: DayData, now: Long, zone: ZoneId): Resurface {
    val today = LocalDate.parse(toDateKey(now, zone))
    val todayKey = today.toString()
    fun on(key: String, age: String): List<ResurfaceItem> =
        data.todos.filter { it.deletedAt == null && !it.isMaster && it.pageId == null && it.createdDateKey == key }.distinctBy { it.recurringSourceId ?: it.id }.map { ResurfaceItem(ResurfaceKind.TODO, it.id, it.title, key, age) } +
            data.notes.filter { it.deletedAt == null && it.createdDateKey == key }.map { ResurfaceItem(ResurfaceKind.NOTE, it.id, noteTitle(it), key, age) } +
            data.bookmarks.filter { it.deletedAt == null && it.pageId == null && it.createdDateKey == key }.map { ResurfaceItem(ResurfaceKind.BOOKMARK, it.id, it.title.ifBlank { it.url }, key, age) } +
            data.events.filter { it.deletedAt == null && it.createdDateKey == key }.map { ResurfaceItem(ResurfaceKind.EVENT, it.id, it.label, key, age) }
    // A repeating todo shows once a day (its occurrences share a series), and a year-ago row always gets a place.
    val monthAgo = on(today.minusMonths(1).toString(), "1 month ago")
    val yearAgo = on(today.minusYears(1).toString(), "1 year ago")
    val onThisDay = (monthAgo.take(if (yearAgo.isEmpty()) RESURFACE_ROWS else RESURFACE_ROWS - 1) + yearAgo).take(RESURFACE_ROWS)
    val stale = data.todos
        .filter { it.deletedAt == null && !it.isMaster && it.pageId == null && it.status == "open" && now - it.createdAt > STALE_DAYS * DAY_MILLIS && (it.dueDateKey == null || it.dueDateKey <= todayKey) }
        .sortedBy { it.createdAt }
    return Resurface(
        onThisDay = onThisDay,
        staleCount = stale.size,
        stale = stale.take(RESURFACE_ROWS).map { ResurfaceItem(ResurfaceKind.TODO, it.id, it.title, it.createdDateKey, "${(now - it.createdAt) / DAY_MILLIS} days") },
    )
}

private const val DAY_MILLIS = 86_400_000L

/** Milliseconds from [now] to the next local midnight in [zone]. */
fun millisUntilNextMidnight(now: Long, zone: ZoneId): Long {
    val next = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return next - now
}
