package com.iambishistha.omanote.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Port of src/app/insights-local.ts (useLocalInsights and its helpers) and InsightsScreen.tsx's
 * period windows. Field names are the web's. Checked by InsightsCorpusTest against the real hook.
 */
enum class InsightsPeriod { WEEK, MONTH, ALL }

data class Breakdown(val todo: Int, val note: Int, val bookmark: Int, val event: Int) {
    val total get() = todo + note + bookmark + event
}

data class NameCount(val name: String, val count: Int)

data class Productivity(
    val completionRate: Int,
    val totalCompleted: Int,
    val totalCreated: Int,
    /** In hours, despite the name (the web measures it in HOUR_MS). */
    val avgDaysToComplete: Int?,
    val medianDaysToComplete: Int?,
    val overdueCount: Int,
    val overdueRate: Int?,
    val todosWithDueDate: Int,
    val createdSparkline: List<Int>,
    val completedSparkline: List<Int>,
    val peakHour: Int?,
    val peakHourCount: Int,
    /** Monday = 0. */
    val peakDay: Int?,
    val peakDayCount: Int,
    val hourCounts: List<Int>,
    val hourBreakdown: List<Breakdown>,
    val dayCounts: List<Int>,
    val dayBreakdown: List<Breakdown>,
)

data class SourceRow(val type: String, val extension: Int, val web: Int)
data class SourceBreakdown(val extension: Int, val web: Int, val byType: List<SourceRow>)

data class Content(
    val todos: Int,
    val notes: Int,
    val bookmarks: Int,
    val bookmarksByExtension: Int,
    val bookmarksByWeb: Int,
    val sourceBreakdown: SourceBreakdown,
    val events: Int,
    val topHashtags: List<NameCount>,
    val canvasActiveDays: Int,
    val canvasTotalArtifacts: Int,
    val canvasDensity: Double,
    val todosSparkline: List<Int>,
    val notesSparkline: List<Int>,
    val bookmarksSparkline: List<Int>,
    val eventsSparkline: List<Int>,
)

data class HeatmapDay(val dateKey: String, val count: Int, val breakdown: Breakdown)
data class Comparison(val todos: Int, val todosDone: Int, val completionRate: Int, val notes: Int, val bookmarks: Int)
data class FolderHighlights(val notes: NameCount?, val bookmarks: NameCount?)
data class Streaks(val currentStreak: Int, val longestStreak: Int)
data class TimingHighlights(val averageDayLabel: String, val averageHourLabel: String, val peakDayLabel: String, val peakHourLabel: String)
data class FavoriteArtifact(val type: String, val count: Int)

data class Insights(
    val productivity: Productivity,
    val content: Content,
    val heatmap: List<HeatmapDay>,
    val comparison: Comparison?,
    val folderHighlights: FolderHighlights,
    val streaks: Streaks,
    val timing: TimingHighlights,
    val favoriteArtifact: FavoriteArtifact,
    /** Every live todo, note, bookmark and event, whatever the period ("total added"). */
    val allTimeArtifacts: Int = 0,
)

private const val DAY_MS = 86_400_000L
private const val WEEK_MS = 7 * DAY_MS
private const val HOUR_MS = DAY_MS / 24
private val DAY_NAMES_SHORT = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

/** JavaScript's Math.round: halves go up. */
internal fun jsRound(x: Double): Long = floor(x + 0.5).toLong()

fun formatInsightsHour(hour: Int): String = when {
    hour == 0 -> "12am"
    hour < 12 -> "${hour}am"
    hour == 12 -> "12pm"
    hour < 24 -> "${hour - 12}pm"
    else -> "${hour}h"
}

/** InsightsScreen's getWindowStart: Monday 00:00 this week, the 1st 00:00 this month, or 0 for all time. */
fun windowStart(period: InsightsPeriod, now: Long, zone: ZoneId): Long {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (period) {
        InsightsPeriod.ALL -> 0
        InsightsPeriod.WEEK -> today.minusDays((today.dayOfWeek.value - 1).toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        InsightsPeriod.MONTH -> today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

/** getPreviousWindow: the 7×24h before this week (as the web counts it), or last month. */
fun previousWindow(period: InsightsPeriod, windowStart: Long, zone: ZoneId): LongRange? = when (period) {
    InsightsPeriod.ALL -> null
    InsightsPeriod.WEEK -> (windowStart - WEEK_MS) until windowStart
    InsightsPeriod.MONTH -> {
        val start = Instant.ofEpochMilli(windowStart).atZone(zone).toLocalDate().minusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        start until windowStart
    }
}

private fun median(values: List<Double>): Double? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 0) jsRound((sorted[mid - 1] + sorted[mid]) / 2 * 10) / 10.0 else jsRound(sorted[mid] * 10) / 10.0
}

private fun buildBuckets(timestamps: List<Long>, windowStart: Long, now: Long, zone: ZoneId): List<Int> {
    val weekly = windowStart == 0L || now - windowStart > 60 * DAY_MS
    if (weekly) {
        val base = now - 52 * WEEK_MS
        val buckets = IntArray(52)
        for (ts in timestamps) {
            val i = Math.floorDiv(ts - base, WEEK_MS)
            if (i in 0..51) buckets[i.toInt()]++
        }
        return buckets.toList()
    }
    val startMs = Instant.ofEpochMilli(windowStart).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    val numDays = ceil((now - startMs).toDouble() / DAY_MS).toInt() + 1
    val buckets = IntArray(numDays)
    for (ts in timestamps) {
        val i = Math.floorDiv(ts - startMs, DAY_MS)
        if (i in 0 until numDays) buckets[i.toInt()]++
    }
    return buckets.toList()
}

data class CreatedItem(val kind: String, val createdAt: Long, val deletedAt: Long?, val folderId: String?, val folderName: String?)

fun buildFolderActivityHighlights(items: List<CreatedItem>): FolderHighlights {
    val noteFolders = linkedMapOf<String, Pair<String, Int>>()
    val categories = linkedMapOf<String, Pair<String, Int>>()
    for (item in items) {
        if (item.deletedAt != null || item.folderId.isNullOrEmpty()) continue
        val (map, fallback) = when (item.kind) {
            "notes" -> noteFolders to "Untitled folder"
            "bookmarks" -> categories to "Untitled category"
            else -> continue
        }
        val name = item.folderName?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
        val current = map[item.folderId] ?: (name to 0)
        map[item.folderId] = (current.first.takeIf { it.isNotBlank() } ?: name) to current.second + 1
    }
    fun top(rows: Map<String, Pair<String, Int>>): NameCount? {
        var best: Pair<String, Int>? = null
        for (row in rows.values) if (best == null || row.second > best.second) best = row
        return best?.let { NameCount(it.first, it.second) }
    }
    return FolderHighlights(top(noteFolders), top(categories))
}

fun buildStreakHighlights(activityDays: List<String>, todayKey: String): Streaks {
    val unique = activityDays.toSortedSet().toList()
    val active = unique.toSet()
    val yesterdayKey = toDateKey(fromDateKey(todayKey).minusDays(1))
    var current = 0
    val start = if (todayKey in active) todayKey else if (yesterdayKey in active) yesterdayKey else null
    if (start != null) {
        var cursor = fromDateKey(start)
        while (toDateKey(cursor) in active) {
            current++
            cursor = cursor.minusDays(1)
        }
    }
    var longest = 0
    var run = 0
    var previous: LocalDate? = null
    for (key in unique) {
        val day = fromDateKey(key)
        run = if (previous == null || previous.plusDays(1) == day) run + 1 else 1
        if (run > longest) longest = run
        previous = day
    }
    return Streaks(current, longest)
}

/** `items` are (createdAt, deletedAt). */
fun buildTimingHighlights(items: List<Pair<Long, Long?>>, zone: ZoneId): TimingHighlights {
    val active = items.filter { it.second == null }
    if (active.isEmpty()) return TimingHighlights("—", "—", "—", "—")
    val dayCounts = IntArray(7)
    val hourCounts = IntArray(24)
    var dayX = 0.0
    var dayY = 0.0
    var hourTotal = 0L
    for ((createdAt, _) in active) {
        val z = Instant.ofEpochMilli(createdAt).atZone(zone)
        val day = z.dayOfWeek.value % 7
        val hour = z.hour
        dayCounts[day]++
        hourCounts[hour]++
        val angle = day / 7.0 * Math.PI * 2
        dayX += cos(angle)
        dayY += sin(angle)
        hourTotal += hour
    }
    val avgDay = (jsRound(((atan2(dayY, dayX) / (Math.PI * 2)) * 7 + 7) % 7) % 7).toInt()
    val avgHour = jsRound(hourTotal.toDouble() / active.size).toInt()
    val peakDay = dayCounts.indices.fold(0) { best, i -> if (dayCounts[i] > dayCounts[best]) i else best }
    val peakHour = hourCounts.indices.fold(0) { best, i -> if (hourCounts[i] > hourCounts[best]) i else best }
    return TimingHighlights(DAY_NAMES_SHORT.getOrElse(avgDay) { "—" }, "around ${formatInsightsHour(avgHour)}", DAY_NAMES_SHORT[peakDay], formatInsightsHour(peakHour))
}

fun buildFavoriteArtifactType(todos: Int, notes: Int, bookmarks: Int): FavoriteArtifact {
    var best = FavoriteArtifact("todos", todos)
    for ((type, count) in listOf("todos" to todos, "notes" to notes, "bookmarks" to bookmarks)) if (count > best.count) best = FavoriteArtifact(type, count)
    return best
}

private fun deletedAtOf(row: Any): Long? = when (row) {
    is Todo -> row.deletedAt
    is Note -> row.deletedAt
    is Bookmark -> row.deletedAt
    is EventEntry -> row.deletedAt
    else -> null
}

private fun isExtension(clientKey: String?) = clientKey?.startsWith("ext_") == true

/**
 * useLocalInsights for one window. Pass every row (deleted ones too, as Dexie holds them) and the
 * whole activity history. Rows are read in id order, as Dexie's primary-key order hands them to the web.
 */
fun computeInsights(
    data: DayData,
    history: List<HistoryItem>,
    noteFolders: List<NoteFolder>,
    categories: List<BookmarkCategory>,
    windowStart: Long,
    previous: LongRange?,
    now: Long,
    zone: ZoneId,
): Insights {
    val allTodos = data.todos.sortedBy { it.id }
    val allNotes = data.notes.sortedBy { it.id }
    val allBookmarks = data.bookmarks.sortedBy { it.id }
    val allEvents = data.events.sortedBy { it.id }
    val startKey = if (windowStart == 0L) null else toDateKey(windowStart, zone)
    fun inWindow(key: String) = startKey == null || key >= startKey
    val todos = allTodos.filter { it.deletedAt == null && inWindow(it.createdDateKey) }
    val notes = allNotes.filter { it.deletedAt == null && inWindow(it.createdDateKey) }
    val bookmarks = allBookmarks.filter { it.deletedAt == null && inWindow(it.createdDateKey) }
    val events = allEvents.filter { it.deletedAt == null && inWindow(it.createdDateKey) }
    fun hourOf(ts: Long) = Instant.ofEpochMilli(ts).atZone(zone).hour
    fun mondayDayOf(ts: Long) = Instant.ofEpochMilli(ts).atZone(zone).dayOfWeek.value - 1

    // Productivity
    val completed = todos.filter { it.status == "done" }
    val times = completed.mapNotNull { t -> t.completedAt?.let { (it - t.createdAt).toDouble() / HOUR_MS } }
    val todayKey = toDateKey(now, zone)
    val withDue = todos.filter { it.dueDateKey != null }
    val overdueCount = withDue.count { t ->
        if (t.status == "open") t.dueDateKey!! < todayKey
        else t.completedAt?.let { it > fromDateKey(t.dueDateKey!!).atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli() } ?: false
    }
    fun breakdowns(size: Int, slot: (Long) -> Int): List<Breakdown> {
        val td = IntArray(size); val nt = IntArray(size); val bm = IntArray(size); val ev = IntArray(size)
        todos.forEach { td[slot(it.createdAt)]++ }
        notes.forEach { nt[slot(it.createdAt)]++ }
        bookmarks.forEach { bm[slot(it.createdAt)]++ }
        events.forEach { ev[slot(it.createdAt)]++ }
        return List(size) { Breakdown(td[it], nt[it], bm[it], ev[it]) }
    }
    val hourBreakdown = breakdowns(24, ::hourOf)
    val hourCounts = hourBreakdown.map { it.total }
    val maxHour = hourCounts.max()
    val dayBreakdown = breakdowns(7, ::mondayDayOf)
    val dayCounts = dayBreakdown.map { it.total }
    val maxDay = dayCounts.max()
    val productivity = Productivity(
        completionRate = if (todos.isNotEmpty()) jsRound(completed.size * 100.0 / todos.size).toInt() else 0,
        totalCompleted = completed.size,
        totalCreated = todos.size,
        avgDaysToComplete = if (times.isNotEmpty()) jsRound(times.sum() / times.size).toInt() else null,
        medianDaysToComplete = median(times)?.let { jsRound(it).toInt() },
        overdueCount = overdueCount,
        overdueRate = if (withDue.isNotEmpty()) jsRound(overdueCount * 100.0 / withDue.size).toInt() else null,
        todosWithDueDate = withDue.size,
        createdSparkline = buildBuckets(todos.map { it.createdAt }, windowStart, now, zone),
        completedSparkline = buildBuckets(completed.mapNotNull { it.completedAt }, windowStart, now, zone),
        peakHour = if (maxHour > 0) hourCounts.indexOf(maxHour) else null,
        peakHourCount = maxHour,
        peakDay = if (maxDay > 0) dayCounts.indexOf(maxDay) else null,
        peakDayCount = maxDay,
        hourCounts = hourCounts,
        hourBreakdown = hourBreakdown,
        dayCounts = dayCounts,
        dayBreakdown = dayBreakdown,
    )

    // Content
    val activeDays = (todos.map { it.createdDateKey } + notes.map { it.createdDateKey } + bookmarks.map { it.createdDateKey } + events.map { it.createdDateKey }).toSet()
    val total = notes.size + bookmarks.size + events.size + todos.size
    val tagCounts = linkedMapOf<String, Int>()
    val tagged = notes.map { buildHashtagsFromText(it.title, it.body) } + events.map { buildHashtagsFromText(it.label, it.notes) } + todos.map { buildHashtagsFromText(it.title, it.notes) }
    for (tags in tagged) for (tag in tags) tagCounts[tag] = (tagCounts[tag] ?: 0) + 1
    fun split(keys: List<String?>) = keys.count(::isExtension) to keys.count { !isExtension(it) }
    val (tExt, tWeb) = split(todos.map { it.clientKey })
    val (nExt, nWeb) = split(notes.map { it.clientKey })
    val (bExt, bWeb) = split(bookmarks.map { it.clientKey })
    val content = Content(
        todos = todos.size,
        notes = notes.size,
        bookmarks = bookmarks.size,
        bookmarksByExtension = bExt,
        bookmarksByWeb = bWeb,
        sourceBreakdown = SourceBreakdown(
            tExt + nExt + bExt, tWeb + nWeb + bWeb,
            listOf(SourceRow("Todos", tExt, tWeb), SourceRow("Notes", nExt, nWeb), SourceRow("Bookmarks", bExt, bWeb), SourceRow("Events", 0, events.size)),
        ),
        events = events.size,
        topHashtags = tagCounts.entries.sortedByDescending { it.value }.take(8).map { NameCount(it.key, it.value) },
        canvasActiveDays = activeDays.size,
        canvasTotalArtifacts = total,
        canvasDensity = if (activeDays.isNotEmpty()) jsRound(total.toDouble() / activeDays.size * 10) / 10.0 else 0.0,
        todosSparkline = buildBuckets(todos.map { it.createdAt }, windowStart, now, zone),
        notesSparkline = buildBuckets(notes.map { it.createdAt }, windowStart, now, zone),
        bookmarksSparkline = buildBuckets(bookmarks.map { it.createdAt }, windowStart, now, zone),
        eventsSparkline = buildBuckets(events.map { it.createdAt }, windowStart, now, zone),
    )

    // Heatmap: what was created or completed, by day.
    val heat = linkedMapOf<String, IntArray>()
    for (item in history.sortedBy { it.id }) {
        if (item.action != "created" && item.action != "completed") continue
        val counts = heat.getOrPut(toDateKey(item.timestamp, zone)) { IntArray(5) }
        counts[0]++
        when (item.module) { "todo" -> counts[1]++; "note" -> counts[2]++; "bookmark" -> counts[3]++; "event" -> counts[4]++ }
    }
    val heatmap = heat.map { (key, c) -> HeatmapDay(key, c[0], Breakdown(c[1], c[2], c[3], c[4])) }

    val comparison = previous?.let { range ->
        val prevKey = toDateKey(range.first, zone)
        val end = range.last + 1
        val pt = allTodos.filter { it.deletedAt == null && it.createdDateKey >= prevKey && it.createdAt < end }
        val done = pt.count { it.status == "done" }
        Comparison(
            todos = pt.size,
            todosDone = done,
            completionRate = if (pt.isNotEmpty()) jsRound(done * 100.0 / pt.size).toInt() else 0,
            notes = allNotes.count { it.deletedAt == null && it.createdDateKey >= prevKey && it.createdAt < end },
            bookmarks = allBookmarks.count { it.deletedAt == null && it.createdDateKey >= prevKey && it.createdAt < end },
        )
    }

    val folderNames = noteFolders.associate { it.id to it.name }
    val categoryNames = categories.associate { it.id to it.name }
    val folderHighlights = buildFolderActivityHighlights(
        allNotes.map { CreatedItem("notes", it.createdAt, it.deletedAt, it.folderId, it.folderId?.let(folderNames::get) ?: it.folderName) } +
            allBookmarks.map { CreatedItem("bookmarks", it.createdAt, it.deletedAt, it.categoryId.ifEmpty { null }, categoryNames[it.categoryId]) },
    )
    return Insights(
        productivity = productivity,
        content = content,
        heatmap = heatmap,
        comparison = comparison,
        folderHighlights = folderHighlights,
        streaks = buildStreakHighlights(history.map { toDateKey(it.timestamp, zone) }, todayKey),
        timing = buildTimingHighlights(
            allTodos.map { it.createdAt to it.deletedAt } + allNotes.map { it.createdAt to it.deletedAt } + allBookmarks.map { it.createdAt to it.deletedAt } + allEvents.map { it.createdAt to it.deletedAt },
            zone,
        ),
        favoriteArtifact = buildFavoriteArtifactType(allTodos.count { it.deletedAt == null }, allNotes.count { it.deletedAt == null }, allBookmarks.count { it.deletedAt == null }),
        allTimeArtifacts = listOf(allTodos, allNotes, allBookmarks, allEvents).sumOf { rows -> rows.count { deletedAtOf(it) == null } },
    )
}
