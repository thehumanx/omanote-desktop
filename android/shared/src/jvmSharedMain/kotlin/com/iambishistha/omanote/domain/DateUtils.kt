package com.iambishistha.omanote.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Port of packages/shared/src/date-utils.ts. Where the web reads the clock (`new Date()`),
 * these take `now` and `zone`. Checked against the TypeScript by DateCorpusTest.
 */

data class DueInput(val dateKey: String, val time: String?, val parsed: ZonedDateTime)

data class TodoDraft(val title: String, val dueDateKey: String?, val dueTime: String?, val recurrence: ParsedRecurrence?)

data class EventDraft(val title: String, val loggedAt: Long)

private fun hhmm(z: ZonedDateTime) = "%02d:%02d".format(z.hour, z.minute)

private fun zoned(now: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(now).atZone(zone)

fun formatDueChip(dueDateKey: String?, dueTime: String?, canvasDateKey: String?, createdDateKey: String?): String {
    if (dueDateKey == null) return ""
    if (canvasDateKey == dueDateKey) return if (dueTime != null) formatTimeLabel(dueTime) else ""
    if (dueTime == null) return formatShortDate(dueDateKey)
    return "${formatTimeLabel(dueTime)}, ${formatShortDate(dueDateKey)}"
}

fun formatShortDate(dateKey: String): String = formatLongDate(fromDateKey(dateKey))

fun isFutureDateKey(canvasDateKey: String, futureDateKey: String?): Boolean = futureDateKey != null && futureDateKey > canvasDateKey

fun formatFutureTodoCanvasLabel(dueDateKey: String?, dueTime: String?): String {
    if (dueDateKey == null) return ""
    val timeLabel = formatTimeLabel(dueTime)
    return if (timeLabel.isNotEmpty()) "Todo for $timeLabel, ${formatShortDate(dueDateKey)}" else "Todo for ${formatShortDate(dueDateKey)}"
}

fun parseNaturalLanguageDueInput(input: String, now: Long, zone: ZoneId): DueInput? {
    val trimmed = normalizeClockTimeInput(input)
    if (trimmed.isEmpty()) return null
    val first = parseNaturalDates(trimmed, zoned(now, zone)).firstOrNull() ?: return null
    return DueInput(toDateKey(first.start.toLocalDate()), if (first.timeCertain) hhmm(first.start) else null, first.start)
}

private fun cleanDraftTitle(value: String): String = value
    .replace(Regex("\\s+"), " ")
    .replaceFirst(Regex("^[,;:.–—-]+\\s*"), "")
    .replaceFirst(Regex("\\s*([,;:.])\\s*$"), "")
    .replaceFirst(Regex("\\s*-\\s*$"), "")
    .replaceFirst(Regex("\\s+\\b(on|by|before|after|from|until|till)\\b\\s*$", RegexOption.IGNORE_CASE), "")
    .trim()

private fun normalizeDraftInput(value: String) = value.replace(Regex("\\s+"), " ").trim()

private val CLOCK_TIME = Regex("""(^|[^\w])(\d{1,2})[.:](\d{2})(?:\s*([ap]\.?m\.?))?(?=\s|$)""", RegexOption.IGNORE_CASE)

private fun normalizeClockTimeInput(value: String): String {
    val trimmed = normalizeDraftInput(value)
    if (trimmed.isEmpty()) return trimmed
    return CLOCK_TIME.replace(trimmed) { m ->
        val prefix = m.groupValues[1]
        val hour = m.groupValues[2].toInt()
        val minute = m.groupValues[3]
        val meridiemRaw = m.groups[4]?.value
        // A bare "5:30" keeps no am/pm, so resolveBareHour can read it as the likelier half of the day.
        val normalized = meridiemRaw?.replace(".", "")?.lowercase() ?: if (hour == 0) "am" else ""
        val suffix = if (meridiemRaw != null || normalized.isNotEmpty()) " $normalized" else ""
        "$prefix$hour:$minute$suffix"
    }
}

private fun pickBest(results: List<NaturalDateResult>): NaturalDateResult? = results.fold(null as NaturalDateResult?) { best, current ->
    if (best == null) return@fold current
    val bestLength = best.text.trim().length
    val currentLength = current.text.trim().length
    when {
        currentLength > bestLength -> current
        currentLength < bestLength -> best
        else -> if (current.index > best.index) current else best
    }
}

private fun stripMatchedPhrase(input: String, match: NaturalDateResult): String {
    val before = input.substring(0, match.index)
    val after = input.substring(minOf(match.index + match.text.length, input.length))
    return cleanDraftTitle("$before $after")
}

fun parseTodoDraftInput(input: String, now: Long, zone: ZoneId): TodoDraft {
    val trimmed = normalizeClockTimeInput(input)
    val todayKey = toDateKey(now, zone)
    if (trimmed.isEmpty()) return TodoDraft("", null, null, null)
    val recurrence = parseRecurrencePhrase(trimmed, todayKey, zone)
    val remainder = recurrence?.cleanedText ?: trimmed
    if (remainder.isEmpty()) return TodoDraft("", todayKey, null, recurrence)
    val reference = zoned(now, zone)
    val best = pickBest(parseNaturalDates(remainder, reference).filter { isDeliberateDate(remainder, it) })
        ?: return TodoDraft(remainder, todayKey, null, recurrence)
    val due = resolveBareHour(best, reference, past = false)
    return TodoDraft(stripMatchedPhrase(remainder, best), toDateKey(due.toLocalDate()), if (best.timeCertain) hhmm(due) else null, recurrence)
}

/** Date words that are never a name: digits, "tomorrow", "next", "in", "ago"… */
private val PLAIN_DATE_WORDS = Regex("""\d|\b(today|tonight|tomorrow|tmr|yesterday|now|next|last|this|coming|ago|in|noon|midnight)\b""", RegexOption.IGNORE_CASE)

/** Words that put a bare weekday or month after them on purpose: "pay rent on monday". */
private val DATE_LEAD_IN = Regex("""\b(on|by|until|till|before|after|due|from|at)\s*$""", RegexOption.IGNORE_CASE)

/** chrono's own match can start with the lead-in: "on friday call bob". */
private val DATE_LEAD = Regex("""^(on|by|until|till|before|after|due|from)\b""", RegexOption.IGNORE_CASE)

/**
 * A date read from bare words ("Friday", "march", "sun", "Friday night") counts only at the end
 * of the line or after "on", "by"… Mid-sentence they're usually part of a name: "Watch Friday
 * Night Lights", "Watch Mon Mothma doc", "sun screen".
 */
internal fun isDeliberateDate(input: String, match: NaturalDateResult): Boolean {
    if (PLAIN_DATE_WORDS.containsMatchIn(match.text) || DATE_LEAD.containsMatchIn(match.text)) return true
    val after = input.substring(minOf(match.index + match.text.length, input.length))
    if (after.trim().all { it in ",;:.!?" }) return true
    return DATE_LEAD_IN.containsMatchIn(input.substring(0, match.index))
}

/** "in 2 hours" and "tonight at 9" already say which half of the day they mean. */
private val RELATIVE_OR_DAYPART = Regex("""\b(hours?|hrs?|minutes?|mins?|ago|now|noon|midnight|morning|afternoon|evening|night|tonight)\b""", RegexOption.IGNORE_CASE)

/**
 * "at 5" with no am/pm: chrono reads it as 5am. People mean the likelier half of the day: 7–11
 * in the morning, 12–6 in the afternoon. With no day named, a todo takes the next time that
 * hour comes round (at 2pm, "at 9" is 9pm); an event stays on the day it's written.
 */
internal fun resolveBareHour(match: NaturalDateResult, reference: ZonedDateTime, past: Boolean): ZonedDateTime {
    val start = match.start
    if ("hour" !in match.certain || "meridiem" in match.certain || start.hour !in 1..12) return start
    if (RELATIVE_OR_DAYPART.containsMatchIn(match.text)) return start
    val clock = start.hour % 12
    val preferred = if (clock in 7..11) clock else clock + 12
    val other = (preferred + 12) % 24
    val dayNamed = match.certain.any { it == "day" || it == "weekday" || it == "month" }
    if (dayNamed) return start.withHour(preferred)
    val today = reference.toLocalDate()
    fun at(day: LocalDate, hour: Int) = ZonedDateTime.ofLocal(day.atTime(hour, start.minute), reference.zone, null)
    if (past) return at(today, preferred)
    return listOf(at(today, preferred), at(today, other)).firstOrNull { it.isAfter(reference) } ?: at(today.plusDays(1), preferred)
}

/**
 * Events are things that happened: "Ran 5k on monday", written on a Friday, means the Monday
 * just gone. A bare weekday that lands ahead of today moves back a week unless the text says
 * "next" or "coming".
 */
private fun backdateWeekday(match: NaturalDateResult, date: ZonedDateTime, reference: ZonedDateTime): ZonedDateTime {
    if ("weekday" !in match.certain || "day" in match.certain) return date
    if (Regex("""\b(next|coming|tomorrow|tmr)\b""", RegexOption.IGNORE_CASE).containsMatchIn(match.text)) return date
    return if (date.toLocalDate().isAfter(reference.toLocalDate())) date.minusWeeks(1) else date
}

fun parseEventDraftInput(input: String, startedAt: Long, zone: ZoneId): EventDraft {
    val trimmed = normalizeClockTimeInput(input)
    if (trimmed.isEmpty()) return EventDraft("", startedAt)
    val reference = zoned(startedAt, zone)
    val best = pickBest(parseNaturalDates(trimmed, reference, forwardDate = false).filter { isDeliberateDate(trimmed, it) })
        ?: return EventDraft(trimmed, startedAt)
    val title = stripMatchedPhrase(trimmed, best)
    if (title.isEmpty()) return EventDraft("", startedAt)
    val start = backdateWeekday(best, resolveBareHour(best, reference, past = true), reference)
    val loggedAt = if (best.timeCertain) {
        start.toInstant().toEpochMilli()
    } else {
        // The parsed day, at the time the composer opened.
        LocalDateTime.of(start.toLocalDate(), reference.toLocalTime()).let { ZonedDateTime.ofLocal(it, zone, null) }.toInstant().toEpochMilli()
    }
    return EventDraft(title, loggedAt)
}

fun parseEventDraftInputForDate(input: String, startedAt: Long, dateKey: String, zone: ZoneId): EventDraft {
    val parsed = parseEventDraftInput(input, startedAt, zone)
    if (parsed.title.isBlank()) return parsed
    val time = zoned(parsed.loggedAt, zone).toLocalTime()
    val loggedAt = ZonedDateTime.ofLocal(LocalDateTime.of(fromDateKey(dateKey), time), zone, null).toInstant().toEpochMilli()
    return EventDraft(parsed.title, loggedAt)
}

private fun daysFromToday(dateKey: String, now: Long, zone: ZoneId): Int =
    ChronoUnit.DAYS.between(fromDateKey(toDateKey(now, zone)), fromDateKey(dateKey)).toInt()

private fun formatRelativeDayLabel(dateKey: String, now: Long, zone: ZoneId): String {
    val diff = daysFromToday(dateKey, now, zone)
    return when {
        diff == 0 -> "today"
        diff == 1 -> "tomorrow"
        diff == -1 -> "yesterday"
        diff > 0 -> "in $diff days"
        else -> "${-diff} days ago"
    }
}

fun formatNaturalLanguageDueInput(dateKey: String?, dueTime: String?, now: Long, zone: ZoneId): String {
    if (dateKey == null) return ""
    val day = formatRelativeDayLabel(dateKey, now, zone)
    return if (dueTime == null) day else "$day ${formatTimeLabel(dueTime)}"
}

fun formatTimestamp(timestamp: Long, zone: ZoneId): String =
    "${formatClockTime(timestamp, zone)}, ${formatLongDate(zoned(timestamp, zone).toLocalDate())}"

/** A moment's time of day, as the app writes it: "12:37PM", "8AM". */
fun formatClockTime(timestamp: Long, zone: ZoneId): String {
    val z = zoned(timestamp, zone)
    val hour = if (z.hour % 12 == 0) 12 else z.hour % 12
    return (if (z.minute == 0) "$hour" else "$hour:%02d".format(z.minute)) + if (z.hour < 12) "AM" else "PM"
}

fun formatCompletedLabel(timestamp: Long?, zone: ZoneId): String = if (timestamp == null || timestamp == 0L) "" else formatTimestamp(timestamp, zone)

fun formatLongDateKey(dateKey: String): String = formatLongDate(fromDateKey(dateKey))

fun formatRelativeGroupHeading(dateKey: String, now: Long, zone: ZoneId): String {
    val diff = daysFromToday(dateKey, now, zone)
    return when {
        diff == 0 -> "Today"
        diff == 1 -> "Tomorrow"
        diff == -1 -> "Yesterday"
        diff > 0 -> "$diff days later"
        else -> "${-diff} days ago"
    }
}

fun formatRelativeEditedAt(timestamp: Long, now: Long, zone: ZoneId): String {
    val diff = ChronoUnit.DAYS.between(fromDateKey(toDateKey(timestamp, zone)), fromDateKey(toDateKey(now, zone))).toInt()
    return when {
        diff <= 0 -> "today"
        diff == 1 -> "yesterday"
        diff < 7 -> "$diff days ago"
        diff < 14 -> "last week"
        diff < 30 -> "${diff / 7} weeks ago"
        diff < 60 -> "last month"
        diff < 365 -> "${diff / 30} months ago"
        diff < 730 -> "last year"
        else -> "${diff / 365} years ago"
    }
}

fun formatOverdueGroupHeading(dateKey: String, now: Long, zone: ZoneId): String {
    val diff = -daysFromToday(dateKey, now, zone)
    return when {
        diff <= 0 -> "Overdue"
        diff == 1 -> "Overdue by 1 day"
        else -> "Overdue by $diff days"
    }
}

fun combineDateKeyAndTime(dateKey: String, time: String, zone: ZoneId): ZonedDateTime {
    val (hour, minute) = time.split(":").map { it.toInt() }
    return ZonedDateTime.ofLocal(LocalDate.parse(dateKey).atTime(hour, minute), zone, null)
}
