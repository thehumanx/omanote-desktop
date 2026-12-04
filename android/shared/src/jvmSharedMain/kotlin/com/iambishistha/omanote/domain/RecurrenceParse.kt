package com.iambishistha.omanote.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Port of packages/shared/src/recurrence-parse.ts: the deterministic recurrence-phrase
 * parser ("every day until december", "every 30 minutes for 6 hours"). Checked against the
 * TypeScript by DateCorpusTest.
 */
sealed interface ParsedRecurrence {
    val cleanedText: String
    val description: String

    data class Series(
        val rule: RecurrenceRule,
        /** "today" | "day" | "start": where the anchor came from. */
        val anchorSource: String,
        override val cleanedText: String,
        override val description: String,
    ) : ParsedRecurrence

    data class Reminder(
        val everyMinutes: Int,
        val durationMinutes: Int?,
        override val cleanedText: String,
        override val description: String,
    ) : ParsedRecurrence
}

private val WEEKDAYS = mapOf(
    "sun" to 0, "sunday" to 0, "mon" to 1, "monday" to 1, "tue" to 2, "tues" to 2, "tuesday" to 2,
    "wed" to 3, "weds" to 3, "wednesday" to 3, "thu" to 4, "thur" to 4, "thurs" to 4, "thursday" to 4,
    "fri" to 5, "friday" to 5, "sat" to 6, "saturday" to 6,
)

private val ORDINALS = mapOf(
    "first" to 1, "1st" to 1, "second" to 2, "2nd" to 2, "third" to 3, "3rd" to 3,
    "fourth" to 4, "4th" to 4, "fifth" to 5, "5th" to 5, "last" to -1,
)

private val MONTHS = linkedMapOf(
    "jan" to 1, "january" to 1, "feb" to 2, "february" to 2, "mar" to 3, "march" to 3, "apr" to 4, "april" to 4,
    "may" to 5, "jun" to 6, "june" to 6, "jul" to 7, "july" to 7, "aug" to 8, "august" to 8,
    "sep" to 9, "sept" to 9, "september" to 9, "oct" to 10, "october" to 10, "nov" to 11, "november" to 11,
    "dec" to 12, "december" to 12,
)

private const val WEEKDAY_PATTERN = "sun(?:day)?|mon(?:day)?|tue(?:s(?:day)?)?|wed(?:nesday|s)?|thu(?:r(?:s(?:day)?)?)?|fri(?:day)?|sat(?:urday)?"
private const val ORDINAL_PATTERN = "first|1st|second|2nd|third|3rd|fourth|4th|fifth|5th|last"
private val MONTH_PATTERN = MONTHS.keys.sortedByDescending { it.length }.joinToString("|")
private const val EVERY = "(?:every|each)"
private val IC = RegexOption.IGNORE_CASE

private data class Span(val start: Int, val end: Int)

private fun MatchResult.span() = Span(range.first, range.last + 1)

private fun removeSpans(input: String, spans: List<Span>): String {
    val sorted = spans.sortedBy { it.start }
    val sb = StringBuilder()
    var cursor = 0
    for (span in sorted) {
        if (span.start > cursor) sb.append(input, cursor, span.start)
        cursor = maxOf(cursor, span.end)
    }
    if (cursor < input.length) sb.append(input, cursor, input.length)
    return sb.toString()
        .replace(Regex("\\s+"), " ")
        .replace(Regex("\\s+([,;:.])"), "$1")
        .replace(Regex("[,;:\\s]+$"), "")
        .replace(Regex("^[,;:\\s]+"), "")
        .trim()
}

private fun daysInMonth(year: Int, month: Int) = LocalDate.of(year, month, 1).lengthOfMonth()

private fun formatDateKey(year: Int, month: Int, day: Int) = "%04d-%02d-%02d".format(year, month, day)

private fun endOfMonthDateKey(month: Int, todayKey: String): String {
    val todayYear = todayKey.substring(0, 4).toInt()
    val todayMonth = todayKey.substring(5, 7).toInt()
    val year = if (month < todayMonth) todayYear + 1 else todayYear
    return formatDateKey(year, month, daysInMonth(year, month))
}

private fun addMonthsToDateKey(dateKey: String, months: Int): String {
    val total = dateKey.substring(0, 4).toInt() * 12 + (dateKey.substring(5, 7).toInt() - 1) + months
    val year = Math.floorDiv(total, 12)
    val month = Math.floorMod(total, 12) + 1
    return formatDateKey(year, month, minOf(dateKey.substring(8, 10).toInt(), daysInMonth(year, month)))
}

private fun parseWeekdayList(text: String): List<RecurrenceWeekday>? {
    val parts = text.split(Regex("\\s*(?:,|and|&)\\s*", IC)).filter { it.isNotEmpty() }
    val out = mutableListOf<RecurrenceWeekday>()
    for (part in parts) {
        val token = part.trim().lowercase()
        val weekday = WEEKDAYS[token] ?: WEEKDAYS[token.removeSuffix("s")] ?: return null
        out += RecurrenceWeekday(weekday)
    }
    return out.ifEmpty { null }
}

private data class Cadence(
    val span: Span,
    val kind: String,
    val freq: String? = null,
    val interval: Int,
    val byWeekday: List<RecurrenceWeekday>? = null,
    val everyMinutes: Int? = null,
    val yearly: Boolean = false,
    val dayOfMonth: Int? = null,
)

private fun isDayOfMonth(day: Int) = day in 1..31

private fun findCadence(input: String): Cadence? {
    Regex(
        "\\b$EVERY\\s+(?:(\\d+)\\s+months?|month(?:s)?|(other)\\s+month)?\\s*(?:on\\s+)?(?:the\\s+)?" +
            "((?:$ORDINAL_PATTERN)(?:\\s*(?:,|and|&)\\s*(?:the\\s+)?(?:$ORDINAL_PATTERN))*)\\s+($WEEKDAY_PATTERN)\\b" +
            "(?:\\s+of\\s+(?:the|each|every)\\s+month)?",
        IC,
    ).find(input)?.let { m ->
        val weekday = WEEKDAYS[m.groupValues[4].lowercase()]
        val ordinals = m.groupValues[3].split(Regex("\\s*(?:,|and|&)\\s*", IC))
            .map { ORDINALS[it.replace(Regex("^the\\s+", IC), "").trim().lowercase()] }
        if (weekday != null && ordinals.all { it != null }) {
            return Cadence(
                span = m.span(), kind = "series", freq = "month",
                interval = m.groups[1]?.value?.toInt() ?: if (m.groups[2] != null) 2 else 1,
                byWeekday = ordinals.distinct().map { RecurrenceWeekday(weekday, it) },
            )
        }
    }

    Regex(
        "\\b$EVERY\\s+(\\d{1,2})(?:st|nd|rd|th)\\b(?!\\s+(?:days?|weeks?|months?|years?|$WEEKDAY_PATTERN)\\b)" +
            "(?:\\s+(?:day\\s+)?of\\s+(?:the|each|every)\\s+month\\b)?",
        IC,
    ).find(input)?.let { m ->
        if (isDayOfMonth(m.groupValues[1].toInt())) {
            return Cadence(span = m.span(), kind = "series", freq = "month", interval = 1, dayOfMonth = m.groupValues[1].toInt())
        }
    }

    Regex("\\b(?:$EVERY\\s+(?:(\\d+)\\s+|(other)\\s+)?years?|yearly|annually)\\b", IC).find(input)?.let { m ->
        val years = m.groups[1]?.value?.toInt() ?: if (m.groups[2] != null) 2 else 1
        if (years < 1) return null
        return Cadence(span = m.span(), kind = "series", freq = "month", interval = years * 12, yearly = true)
    }

    Regex("\\b$EVERY\\s+weekday\\b", IC).find(input)?.let { m ->
        return Cadence(span = m.span(), kind = "series", freq = "week", interval = 1, byWeekday = (1..5).map { RecurrenceWeekday(it) })
    }
    Regex("\\b$EVERY\\s+weekends?\\b", IC).find(input)?.let { m ->
        return Cadence(span = m.span(), kind = "series", freq = "week", interval = 1, byWeekday = listOf(0, 6).map { RecurrenceWeekday(it) })
    }

    Regex("\\b$EVERY\\s+((?:$WEEKDAY_PATTERN)(?:\\s*(?:,|and|&)\\s*(?:$WEEKDAY_PATTERN))*)\\b", IC).find(input)?.let { m ->
        parseWeekdayList(m.groupValues[1])?.let { byWeekday ->
            return Cadence(span = m.span(), kind = "series", freq = "week", interval = 1, byWeekday = byWeekday)
        }
    }

    Regex("\\b$EVERY\\s+(?:(\\d+)\\s+|(other)\\s+)?(minutes?|mins?|hours?|hrs?|days?|weeks?|months?)\\b", IC).find(input)?.let { m ->
        val interval = m.groups[1]?.value?.toInt() ?: if (m.groups[2] != null) 2 else 1
        if (interval < 1) return null
        val unit = m.groupValues[3].lowercase()
        if (unit.startsWith("min")) return Cadence(span = m.span(), kind = "reminder", interval = interval, everyMinutes = interval)
        if (unit.startsWith("h")) return Cadence(span = m.span(), kind = "reminder", interval = interval, everyMinutes = interval * 60)
        val freq = if (unit.startsWith("day")) "day" else if (unit.startsWith("week")) "week" else "month"
        return Cadence(span = m.span(), kind = "series", freq = freq, interval = interval)
    }

    Regex("\\b(daily|weekly|monthly|everyday)\\b", IC).find(input)?.let { m ->
        val word = m.groupValues[1].lowercase()
        val freq = if (word == "weekly") "week" else if (word == "monthly") "month" else "day"
        return Cadence(span = m.span(), kind = "series", freq = freq, interval = 1)
    }
    return null
}

private fun overlapsAny(span: Span, claimed: List<Span>) = claimed.any { span.start < it.end && it.start < span.end }

private fun firstUnclaimed(input: String, pattern: Regex, claimed: List<Span>): MatchResult? =
    pattern.findAll(input).firstOrNull { !overlapsAny(it.span(), claimed) }

private fun findDayOfMonth(input: String, claimed: List<Span>): Pair<Span, Int>? {
    val patterns = listOf(
        Regex("\\b(?:on\\s+)?(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)\\b(?:\\s+(?:day\\s+)?of\\b(?:\\s+(?:the|each)\\s+month\\b)?)?", IC),
        Regex("\\bon\\s+(?:the\\s+)?day\\s+(\\d{1,2})\\b", IC),
        Regex("\\bon\\s+the\\s+(\\d{1,2})\\b(?!\\s*(?::|\\.\\d|am\\b|pm\\b|a\\.m|p\\.m|times\\b|x\\b|min|hours?\\b|hrs?\\b))", IC),
    )
    for (p in patterns) {
        val m = firstUnclaimed(input, p, claimed)
        if (m != null && isDayOfMonth(m.groupValues[1].toInt())) return m.span() to m.groupValues[1].toInt()
    }
    return null
}

private fun findDayOfYear(input: String, claimed: List<Span>): Triple<Span, Int, Int>? {
    val monthFirst = Regex("\\b(?:on\\s+)?(?:the\\s+)?($MONTH_PATTERN)\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b", IC)
    val dayFirst = Regex("\\b(?:on\\s+)?(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH_PATTERN)\\b", IC)
    firstUnclaimed(input, monthFirst, claimed)?.let { a ->
        val month = MONTHS[a.groupValues[1].lowercase()]
        val day = a.groupValues[2].toInt()
        if (month != null && isDayOfMonth(day)) return Triple(a.span(), month, day)
    }
    firstUnclaimed(input, dayFirst, claimed)?.let { b ->
        val month = MONTHS[b.groupValues[2].lowercase()]
        val day = b.groupValues[1].toInt()
        if (month != null && isDayOfMonth(day)) return Triple(b.span(), month, day)
    }
    return null
}

private fun findWeekdaysOn(input: String, claimed: List<Span>): Pair<Span, List<RecurrenceWeekday>>? {
    val day = "(?:$WEEKDAY_PATTERN)s?"
    val m = firstUnclaimed(input, Regex("\\bon\\s+($day(?:\\s*(?:,|and|&)\\s*$day)*)\\b", IC), claimed) ?: return null
    val byWeekday = parseWeekdayList(m.groupValues[1]) ?: return null
    return m.span() to byWeekday
}

private fun noonOf(dateKey: String, zone: ZoneId): ZonedDateTime = ZonedDateTime.ofLocal(LocalDate.parse(dateKey).atTime(12, 0), zone, null)

private fun findStart(input: String, todayKey: String, claimed: List<Span>, zone: ZoneId): Pair<Span, String>? {
    val m = firstUnclaimed(input, Regex("\\b(?:starting|beginning|from|effective)\\s+(?:on\\s+|from\\s+)?([^,;]+)", IC), emptyList()) ?: return null
    val phrase = m.groupValues[1]
    val first = parseNaturalDates(phrase, noonOf(todayKey, zone)).firstOrNull() ?: return null
    if (first.index != 0) return null
    val span = Span(m.range.first, m.range.first + m.value.indexOf(phrase) + first.text.length)
    if (overlapsAny(span, claimed)) return null
    return span to toDateKey(first.start.toLocalDate())
}

private fun nextDayOfMonth(fromKey: String, day: Int): String {
    var year = fromKey.substring(0, 4).toInt()
    var month = fromKey.substring(5, 7).toInt()
    if (fromKey.substring(8, 10).toInt() > day) month += 1
    repeat(24) {
        if (month > 12) {
            month = 1; year += 1
        }
        if (day <= daysInMonth(year, month)) return formatDateKey(year, month, day)
        month += 1
    }
    return fromKey
}

private fun nextDayOfYear(fromKey: String, month: Int, day: Int): String {
    var year = fromKey.substring(0, 4).toInt()
    if (formatDateKey(year, month, minOf(day, 28)) < fromKey && formatDateKey(year, month, day) < fromKey) year += 1
    repeat(8) {
        if (day <= daysInMonth(year, month)) {
            val candidate = formatDateKey(year, month, day)
            if (candidate >= fromKey) return candidate
        }
        year += 1
    }
    return fromKey
}

private fun findUntil(input: String, todayKey: String, zone: ZoneId): Pair<Span, String>? {
    Regex("\\b(?:until|till|through|thru)\\s+(?:the\\s+)?(?:end\\s+of\\s+)?($MONTH_PATTERN)\\b(?!\\s+\\d)", IC).find(input)?.let { m ->
        return m.span() to endOfMonthDateKey(MONTHS[m.groupValues[1].lowercase()]!!, todayKey)
    }
    Regex("\\b(?:until|till|through|thru)\\s+([^,;]+)", IC).find(input)?.let { m ->
        val first = parseNaturalDates(m.groupValues[1], noonOf(todayKey, zone)).firstOrNull()
        if (first != null && first.index == 0) {
            return Span(m.range.first, m.range.first + m.value.indexOf(first.text) + first.text.length) to toDateKey(first.start.toLocalDate())
        }
    }
    return null
}

private data class Duration(val span: Span, val amount: Int, val unit: String)

private fun findDuration(input: String): Duration? {
    val m = Regex("\\bfor\\s+(?:the\\s+)?(?:next\\s+)?(\\d+)\\s+(minutes?|mins?|hours?|hrs?|days?|weeks?|months?)\\b", IC).find(input) ?: return null
    val amount = m.groupValues[1].toInt()
    if (amount < 1) return null
    return Duration(m.span(), amount, m.groupValues[2].lowercase())
}

private fun findCount(input: String): Pair<Span, Int>? {
    val m = Regex("\\b(?:for\\s+)?(\\d+)\\s*(?:times|x)\\b", IC).find(input) ?: return null
    val count = m.groupValues[1].toInt()
    if (count < 1) return null
    return m.span() to count
}

private fun durationToMinutes(amount: Int, unit: String): Int? = when {
    unit.startsWith("min") -> amount
    unit.startsWith("h") -> amount * 60
    else -> null
}

private fun durationToUntilDateKey(amount: Int, unit: String, todayKey: String): String? {
    val raw = when {
        unit.startsWith("day") -> addDaysToDateKey(todayKey, amount)
        unit.startsWith("week") -> addDaysToDateKey(todayKey, amount * 7)
        unit.startsWith("month") -> addMonthsToDateKey(todayKey, amount)
        else -> null
    }
    return raw?.let { addDaysToDateKey(it, -1) }
}

data class ReminderFields(val reminderEveryMinutes: Int, val reminderUntil: Long, val dueDateKey: String, val dueTime: String)

/** Concrete todo fields for a sub-daily reminder, at save time. */
fun materializeReminderFields(parsed: ParsedRecurrence.Reminder, now: Long, zone: ZoneId): ReminderFields {
    val firstFireAt = now + parsed.everyMinutes * 60_000L
    val nowZ = Instant.ofEpochMilli(now).atZone(zone)
    val endOfDay = ZonedDateTime.ofLocal(LocalDateTime.of(nowZ.toLocalDate(), java.time.LocalTime.of(23, 59)), zone, null).toInstant().toEpochMilli()
    val until = maxOf(parsed.durationMinutes?.let { now + it * 60_000L } ?: endOfDay, firstFireAt)
    val fire = Instant.ofEpochMilli(firstFireAt).atZone(zone)
    return ReminderFields(parsed.everyMinutes, until, toDateKey(fire.toLocalDate()), "%02d:%02d".format(fire.hour, fire.minute))
}

private val START_LABEL = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

fun parseRecurrencePhrase(input: String, todayKey: String, zone: ZoneId): ParsedRecurrence? {
    val cadence = findCadence(input) ?: return null
    val spans = mutableListOf(cadence.span)
    val until = findUntil(input, todayKey, zone)
    val duration = findDuration(input)
    val count = findCount(input)

    if (cadence.kind == "reminder") {
        val every = cadence.everyMinutes ?: return null
        if (every > 24 * 60) return null
        var durationMinutes: Int? = null
        var fireCount: Int? = null
        if (duration != null) {
            durationToMinutes(duration.amount, duration.unit)?.let { durationMinutes = it }
            spans += duration.span
        } else if (count != null) {
            fireCount = count.second
            durationMinutes = count.second * every
            spans += count.first
        }
        val everyLabel = if (every % 60 == 0) "${every / 60} ${if (every == 60) "hour" else "hours"}" else "$every min"
        val windowLabel = when {
            fireCount != null -> ", $fireCount ${if (fireCount == 1) "time" else "times"}"
            durationMinutes != null -> {
                val d = durationMinutes!!
                if (d % 60 == 0) " for ${d / 60} ${if (d == 60) "hour" else "hours"}" else " for $d min"
            }
            else -> ""
        }
        return ParsedRecurrence.Reminder(every, durationMinutes, removeSpans(input, spans), "reminds every $everyLabel$windowLabel")
    }

    var untilDateKey: String? = null
    if (until != null) {
        untilDateKey = until.second
        spans += until.first
    } else if (duration != null) {
        durationToUntilDateKey(duration.amount, duration.unit, todayKey)?.let {
            untilDateKey = it
            spans += duration.span
        }
    }
    var ruleCount: Int? = null
    if (count != null) {
        ruleCount = count.second
        spans += count.first
    }

    // Every phrase is claimed once, as on the web; the duration span counts as claimed even
    // when it didn't set the end date (the TypeScript lists it regardless).
    val claimed = listOfNotNull(cadence.span, until?.first, duration?.span, count?.first).toMutableList()
    fun claim(span: Span) {
        spans += span
        claimed += span
    }

    val start = findStart(input, todayKey, claimed, zone)
    if (start != null) claim(start.first)
    val from = start?.second ?: todayKey
    var anchorDateKey = from
    var anchorSource = if (start != null) "start" else "today"
    var byWeekday = cadence.byWeekday

    if (cadence.freq == "month" && byWeekday == null) {
        if (cadence.yearly) {
            findDayOfYear(input, claimed)?.let { (span, month, day) ->
                claim(span)
                anchorDateKey = nextDayOfYear(from, month, day)
                anchorSource = "day"
            }
        } else {
            val found = if (cadence.dayOfMonth == null) findDayOfMonth(input, claimed) else null
            found?.let { claim(it.first) }
            (cadence.dayOfMonth ?: found?.second)?.let {
                anchorDateKey = nextDayOfMonth(from, it)
                anchorSource = "day"
            }
        }
    } else if (cadence.freq == "week" && byWeekday == null) {
        findWeekdaysOn(input, claimed)?.let { (span, days) ->
            claim(span)
            byWeekday = days
        }
    }

    val rule = RecurrenceRule(
        freq = cadence.freq!!,
        interval = cadence.interval,
        byWeekday = byWeekday,
        anchorDateKey = anchorDateKey,
        untilDateKey = untilDateKey,
        count = ruleCount,
    )
    val startLabel = if (anchorSource == "start") " from ${LocalDate.parse(anchorDateKey).format(START_LABEL)}" else ""
    return ParsedRecurrence.Series(rule, anchorSource, removeSpans(input, spans), "repeats ${describeRecurrenceRule(rule)}$startLabel")
}
