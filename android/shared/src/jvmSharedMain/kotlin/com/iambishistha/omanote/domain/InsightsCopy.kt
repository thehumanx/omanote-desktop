package com.iambishistha.omanote.domain

import kotlin.math.abs

/**
 * The plain sentences the Insights cards say (spec: every widget says one thing about how you
 * work). Neutral on purpose: no praise, no scolding, no exclamation marks.
 */

fun periodNoun(period: InsightsPeriod): String = when (period) {
    InsightsPeriod.WEEK -> "week"
    InsightsPeriod.MONTH -> "month"
    InsightsPeriod.ALL -> "time"
}

fun partOfDay(hour: Int): String = when (hour) {
    in 5..11 -> "mornings"
    in 12..16 -> "afternoons"
    in 17..21 -> "evenings"
    else -> "nights"
}

private fun nothingYet(period: InsightsPeriod) = if (period == InsightsPeriod.ALL) "Nothing captured yet." else "Nothing captured this ${periodNoun(period)} yet."

/** The hour with the most, or null when there is nothing. */
private fun peak(series: List<Int>): Int? = series.indices.maxByOrNull { series[it] }?.takeIf { series[it] > 0 }

/** The kind there is most of, in the words a sentence uses for it. */
private fun topKind(b: Breakdown): String = listOf("todos" to b.todo, "notes" to b.note, "links" to b.bookmark, "events" to b.event).maxBy { it.second }.first

private fun total(hours: List<Breakdown>) = hours.fold(Breakdown(0, 0, 0, 0)) { a, b -> Breakdown(a.todo + b.todo, a.note + b.note, a.bookmark + b.bookmark, a.event + b.event) }

fun recapSentence(r: Recap, hourBreakdown: List<Breakdown>, period: InsightsPeriod): String {
    if (r.captured == 0 && r.done == 0 && r.activeDays == 0) return nothingYet(period)
    // Finished is its own fact: todos done in the period, whenever they were added.
    val finished = if (r.done == 1) "1 todo" else "${r.done} todos"
    val days = "${r.activeDays} of ${r.dayCount} days"
    val when_ = peak(hourBreakdown.map { it.total })?.let { ", mostly in the ${partOfDay(it)}" } ?: ""
    if (r.captured == 0) return "You finished $finished on $days$when_."
    val things = if (r.captured == 1) "1 thing" else "${r.captured} things"
    val todos = if (r.done > 0) " and finished $finished" else ""
    return "You captured $things on $days$todos$when_."
}

enum class RhythmKind { ALL, TODO, NOTE, BOOKMARK, EVENT }

/** Fewer than this in the shown series and a "most around" would be a guess. */
private const val RHYTHM_MIN = 5

fun rhythmSentence(kind: RhythmKind, finishing: Boolean, added: List<Int>, finished: List<Int>, hourBreakdown: List<Breakdown>): String {
    val shown = if (finishing) finished else added
    val at = peak(shown)
    if (shown.sum() < RHYTHM_MIN || at == null) return "Not enough yet to see a pattern."
    val hour = formatInsightsHour(at)
    if (finishing) {
        // "Hours after" only when adding and finishing peak 3+ hours apart (around the clock).
        val addAt = peak(hourBreakdown.map { it.todo })
        val apart = addAt?.let { abs(it - at).let { d -> minOf(d, 24 - d) } } ?: 0
        return "You tick todos off around $hour" + if (apart >= 3) ", long after you add them." else "."
    }
    return when (kind) {
        RhythmKind.ALL -> "Most of what you save lands around $hour, mostly ${topKind(total(hourBreakdown))}."
        RhythmKind.TODO -> "You add todos around $hour."
        RhythmKind.NOTE -> "Notes come around $hour."
        RhythmKind.BOOKMARK -> "Links come around $hour."
        RhythmKind.EVENT -> "Events get logged around $hour."
    }
}

/** Fewer finished todos with a target date than this and a "usually" would be a guess. */
const val FOLLOW_MIN = 3

fun followThroughHeadline(f: FollowThrough): String {
    val m = f.medianLateDays
    if (f.withTarget < FOLLOW_MIN || m == null) return "Finish a few todos that have a date to see this."
    return when {
        m == 0 -> "Usually on the day"
        m == 1 -> "Usually a day late"
        m > 1 -> "Usually $m days late"
        m == -1 -> "Usually a day early"
        else -> "Usually ${-m} days early"
    }
}

fun captureSentence(counts: Breakdown, previous: Comparison?, period: InsightsPeriod): String {
    if (counts.total == 0) return nothingYet(period)
    val kind = topKind(counts)
    val noun = periodNoun(period)
    val now = when (kind) { "todos" -> counts.todo; "notes" -> counts.note; "links" -> counts.bookmark; else -> counts.event }
    // Last period's count of the same kind (the comparison has no events).
    val before = previous?.let { when (kind) { "todos" -> it.todos; "notes" -> it.notes; "links" -> it.bookmarks; else -> null } }
    val vs = when {
        before == null || before == now -> "."
        now > before -> ", more than last $noun."
        else -> ", fewer than last $noun."
    }
    if (period == InsightsPeriod.ALL) return "Mostly $kind."
    return "Mostly $kind this $noun$vs"
}

/** The recap's change since last period, as one quiet line ("6 more than last week · 3 more done"); null for all time. */
fun recapChange(r: Recap, period: InsightsPeriod): String? {
    val captured = r.capturedDelta ?: return null
    val last = "last ${periodNoun(period)}"
    val parts = mutableListOf<String>()
    when {
        captured > 0 -> parts += "$captured more than $last"
        captured < 0 -> parts += "${-captured} fewer than $last"
    }
    when {
        (r.doneDelta ?: 0) > 0 -> parts += "${r.doneDelta} more done"
        (r.doneDelta ?: 0) < 0 -> parts += "${-r.doneDelta!!} fewer done"
    }
    return if (parts.isEmpty()) "Same as $last" else parts.joinToString(" · ")
}

/** How todos with a date were finished, as words: "3 early · 6 on the day · 4 a day or two late · 1 later". */
fun followLegend(f: FollowThrough): String = listOf(
    f.early to "early", f.onTime to "on the day", f.late to "a day or two late", f.later to "later",
).filter { it.first > 0 }.joinToString(" · ") { "${it.first} ${it.second}" }

/** What's open right now: past its date, and how the open count moved ("2 more open than on Monday"); null when there's nothing to say. */
fun openLine(f: FollowThrough, period: InsightsPeriod): String? {
    val parts = mutableListOf<String>()
    if (f.overdueNow > 0) parts += if (f.overdueNow == 1) "1 past its date" else "${f.overdueNow} past their date"
    val since = if (period == InsightsPeriod.MONTH) "on the 1st" else "on Monday"
    f.backlogDelta?.let { d ->
        if (d > 0) parts += "$d more open than $since"
        if (d < 0) parts += "${-d} fewer open than $since"
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** The period's things by kind, most first, kinds with none left out: "17 links · 11 todos · 8 notes". */
fun keepCounts(b: Breakdown): String = listOf(
    b.bookmark to ("link" to "links"), b.todo to ("todo" to "todos"), b.note to ("note" to "notes"), b.event to ("event" to "events"),
).filter { it.first > 0 }.sortedByDescending { it.first }.joinToString(" · ") { (n, w) -> "$n ${if (n == 1) w.first else w.second}" }

/** Where things went: the busiest bookmark category and note folder, busiest first. */
fun foldersLine(h: FolderHighlights): String? {
    val names = listOfNotNull(h.notes, h.bookmarks).sortedByDescending { it.count }.map { it.name }
    return if (names.isEmpty()) null else "Most went to ${names.joinToString(" and ")}"
}
