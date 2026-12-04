package com.iambishistha.omanote.domain

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Port of packages/shared/src/recurrence.ts: the recurrence engine for repeating todos.
 *
 * All date math is on day numbers (days since 1970-01-01) derived from day keys, so time
 * zones and DST can never shift an occurrence. Checked against the TypeScript by
 * RecurrenceCorpusTest.
 */
@Serializable
data class RecurrenceWeekday(
    /** 0 = Sunday … 6 = Saturday. */
    val weekday: Int,
    /** Monthly rules: 1..5 = first..fifth, -1 = last, -2 = second-to-last. */
    val ordinal: Int? = null,
)

@Serializable
data class RecurrenceRule(
    /** "day" | "week" | "month". */
    val freq: String,
    val interval: Int,
    val byWeekday: List<RecurrenceWeekday>? = null,
    val anchorDateKey: String,
    val untilDateKey: String? = null,
    val count: Int? = null,
    val exceptions: List<String>? = null,
)

/** Iteration guard for open-ended searches: ~40 years of monthly blocks. */
private const val MAX_BLOCK_SCAN = 520
private val WEEKDAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

const val MAX_RECURRENCE_COUNT = 3650
const val MAX_RECURRENCE_INTERVAL = 1000

// ------------------------------------------------------------------ day-number primitives

private fun parts(dateKey: String) = Triple(dateKey.substring(0, 4).toInt(), dateKey.substring(5, 7).toInt(), dateKey.substring(8, 10).toInt())

private fun dayNumber(dateKey: String): Long {
    val (y, m, d) = parts(dateKey)
    return makeDayNumber(y, m, d)
}

/** Like JavaScript's Date.UTC, out-of-range days roll over into neighbouring months. */
private fun makeDayNumber(year: Int, month: Int, day: Int): Long =
    LocalDate.of(year, month, 1).toEpochDay() + (day - 1)

private fun dayNumberToDateKey(dayNum: Long): String = LocalDate.ofEpochDay(dayNum).toString()

/** 0 = Sunday … 6 = Saturday. Day 0 (1970-01-01) was a Thursday. */
private fun weekdayOfDayNumber(dayNum: Long): Int = Math.floorMod(dayNum + 4, 7L).toInt()

private fun weekIndex(dayNum: Long): Long = Math.floorDiv(dayNum + 4, 7L)

private fun weekStartDayNumber(week: Long): Long = week * 7 - 4

private fun daysInMonth(year: Int, month: Int): Int = LocalDate.of(year, month, 1).lengthOfMonth()

private fun monthIndex(dateKey: String): Long {
    val (y, m, _) = parts(dateKey)
    return y * 12L + (m - 1)
}

private fun monthIndexToParts(index: Long): Pair<Int, Int> = Math.floorDiv(index, 12L).toInt() to (Math.floorMod(index, 12L).toInt() + 1)

private fun nthWeekdayOfMonth(year: Int, month: Int, weekday: Int, ordinal: Int): Long? {
    val total = daysInMonth(year, month)
    if (ordinal > 0) {
        val firstWeekday = weekdayOfDayNumber(makeDayNumber(year, month, 1))
        val day = 1 + Math.floorMod(weekday - firstWeekday + 7, 7) + (ordinal - 1) * 7
        return if (day <= total) makeDayNumber(year, month, day) else null
    }
    if (ordinal < 0) {
        val lastWeekday = weekdayOfDayNumber(makeDayNumber(year, month, total))
        val day = total - Math.floorMod(lastWeekday - weekday + 7, 7) + (ordinal + 1) * 7
        return if (day >= 1) makeDayNumber(year, month, day) else null
    }
    return null
}

// ------------------------------------------------------------------ block enumeration

private fun normalizedWeekdays(rule: RecurrenceRule): List<Int> {
    val anchorWeekday = weekdayOfDayNumber(dayNumber(rule.anchorDateKey))
    val days = if (!rule.byWeekday.isNullOrEmpty()) rule.byWeekday.map { it.weekday } else listOf(anchorWeekday)
    return days.distinct().sorted()
}

private fun occurrencesInBlock(rule: RecurrenceRule, block: Long): List<Long> {
    if (rule.freq == "day") return listOf(dayNumber(rule.anchorDateKey) + block * rule.interval)
    if (rule.freq == "week") {
        val start = weekStartDayNumber(weekIndex(dayNumber(rule.anchorDateKey)) + block * rule.interval)
        return normalizedWeekdays(rule).map { start + it }
    }
    val (year, month) = monthIndexToParts(monthIndex(rule.anchorDateKey) + block * rule.interval)
    if (!rule.byWeekday.isNullOrEmpty()) {
        return rule.byWeekday.mapNotNull { nthWeekdayOfMonth(year, month, it.weekday, it.ordinal ?: 1) }.distinct().sorted()
    }
    val anchorDay = parts(rule.anchorDateKey).third
    return listOf(makeDayNumber(year, month, minOf(anchorDay, daysInMonth(year, month))))
}

private fun blockOf(rule: RecurrenceRule, dayNum: Long): Pair<Long, Boolean> {
    val diff = when (rule.freq) {
        "day" -> dayNum - dayNumber(rule.anchorDateKey)
        "week" -> weekIndex(dayNum) - weekIndex(dayNumber(rule.anchorDateKey))
        else -> monthIndex(dayNumberToDateKey(dayNum)) - monthIndex(rule.anchorDateKey)
    }
    val interval = rule.interval.toLong()
    return Math.floorDiv(diff, interval) to (Math.floorMod(diff, interval) == 0L)
}

private fun occurrenceNumber(rule: RecurrenceRule, dayNum: Long): Int? {
    val anchorDayNum = dayNumber(rule.anchorDateKey)
    if (dayNum < anchorDayNum) return null
    val (block, active) = blockOf(rule, dayNum)
    if (!active) return null
    var counted = 0
    var current = 0L
    while (current <= block) {
        for (occurrence in occurrencesInBlock(rule, current)) {
            if (occurrence < anchorDayNum) continue
            if (current == block && occurrence > dayNum) break
            counted += 1
            if (current == block && occurrence == dayNum) return counted
            if (rule.count != null && counted >= rule.count) {
                return if (current == block && occurrence == dayNum) counted else null
            }
        }
        current += 1
    }
    return null
}

private fun withinBounds(rule: RecurrenceRule, dayNum: Long): Boolean {
    if (rule.untilDateKey != null && dayNum > dayNumber(rule.untilDateKey)) return false
    if (rule.count != null) {
        val position = occurrenceNumber(rule, dayNum)
        return position != null && position <= rule.count
    }
    return true
}

// ------------------------------------------------------------------ public API

private val DATE_KEY = Regex("""^\d{4}-\d{2}-\d{2}$""")

fun addDaysToDateKey(dateKey: String, days: Int): String = dayNumberToDateKey(dayNumber(dateKey) + days)

fun isValidRecurrenceRule(rule: RecurrenceRule): Boolean {
    if (rule.interval < 1 || rule.interval > MAX_RECURRENCE_INTERVAL) return false
    if (rule.count != null && (rule.count < 1 || rule.count > MAX_RECURRENCE_COUNT)) return false
    if (!DATE_KEY.matches(rule.anchorDateKey)) return false
    if (rule.untilDateKey != null && !DATE_KEY.matches(rule.untilDateKey)) return false
    rule.byWeekday?.forEach { entry ->
        if (entry.weekday < 0 || entry.weekday > 6) return false
        if (entry.ordinal != null && (entry.ordinal == 0 || entry.ordinal > 5 || entry.ordinal < -5)) return false
    }
    rule.exceptions?.let { exceptions ->
        if (exceptions.size > MAX_RECURRENCE_COUNT) return false
        if (exceptions.any { !DATE_KEY.matches(it) }) return false
    }
    return true
}

fun occursOnDateKey(rule: RecurrenceRule, dateKey: String): Boolean {
    val dayNum = dayNumber(dateKey)
    if (dayNum < dayNumber(rule.anchorDateKey)) return false
    if (rule.exceptions?.contains(dateKey) == true) return false
    val (block, active) = blockOf(rule, dayNum)
    if (!active) return false
    if (dayNum !in occurrencesInBlock(rule, block)) return false
    return withinBounds(rule, dayNum)
}

fun nextOccurrenceOnOrAfter(rule: RecurrenceRule, dateKey: String): String? {
    val anchorDayNum = dayNumber(rule.anchorDateKey)
    val fromDayNum = maxOf(dayNumber(dateKey), anchorDayNum)
    val startBlock = maxOf(0L, blockOf(rule, fromDayNum).first)
    for (step in 0 until MAX_BLOCK_SCAN) {
        for (occurrence in occurrencesInBlock(rule, startBlock + step)) {
            if (occurrence < fromDayNum || occurrence < anchorDayNum) continue
            if (rule.untilDateKey != null && occurrence > dayNumber(rule.untilDateKey)) return null
            if (rule.count != null) {
                val position = occurrenceNumber(rule, occurrence)
                if (position == null || position > rule.count) return null
            }
            if (rule.exceptions?.contains(dayNumberToDateKey(occurrence)) == true) continue
            return dayNumberToDateKey(occurrence)
        }
    }
    return null
}

fun previousOccurrenceOnOrBefore(rule: RecurrenceRule, dateKey: String): String? {
    val anchorDayNum = dayNumber(rule.anchorDateKey)
    var toDayNum = dayNumber(dateKey)
    if (rule.untilDateKey != null) toDayNum = minOf(toDayNum, dayNumber(rule.untilDateKey))
    if (toDayNum < anchorDayNum) return null
    val startBlock = blockOf(rule, toDayNum).first
    var step = 0
    while (startBlock - step >= 0 && step < MAX_BLOCK_SCAN) {
        val candidates = occurrencesInBlock(rule, startBlock - step).filter { it in anchorDayNum..toDayNum }.reversed()
        for (occurrence in candidates) {
            if (rule.count != null) {
                val position = occurrenceNumber(rule, occurrence) ?: continue
                if (position > rule.count) continue
            }
            if (rule.exceptions?.contains(dayNumberToDateKey(occurrence)) == true) continue
            return dayNumberToDateKey(occurrence)
        }
        step += 1
    }
    return null
}

// ------------------------------------------------------------------ descriptions

private val ORDINAL_LABELS = mapOf(1 to "first", 2 to "second", 3 to "third", 4 to "fourth", 5 to "fifth", -1 to "last", -2 to "second-to-last")
private val UNTIL_FORMAT = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

private fun ordinalDayLabel(day: Int): String {
    val mod100 = day % 100
    if (mod100 in 11..13) return "${day}th"
    return when (day % 10) {
        1 -> "${day}st"
        2 -> "${day}nd"
        3 -> "${day}rd"
        else -> "${day}th"
    }
}

private fun formatUntilLabel(dateKey: String): String = LocalDate.ofEpochDay(dayNumber(dateKey)).format(UNTIL_FORMAT)

private fun yearsOf(rule: RecurrenceRule): Int? =
    if (rule.freq == "month" && rule.byWeekday.isNullOrEmpty() && rule.interval % 12 == 0) rule.interval / 12 else null

private fun times(count: Int) = "$count ${if (count == 1) "time" else "times"}"

fun describeRecurrenceRule(rule: RecurrenceRule): String {
    yearsOf(rule)?.let { years ->
        var yearly = "${if (years == 1) "every year" else "every $years years"} on ${formatUntilLabel(rule.anchorDateKey)}"
        if (rule.untilDateKey != null) yearly += " until ${formatUntilLabel(rule.untilDateKey)}"
        if (rule.count != null) yearly += ", ${times(rule.count)}"
        return yearly
    }
    var base = if (rule.interval == 1) "every ${rule.freq}" else "every ${rule.interval} ${rule.freq}s"
    if (rule.freq == "week") {
        base += " on ${normalizedWeekdays(rule).joinToString(", ") { WEEKDAY_LABELS[it] }}"
    } else if (rule.freq == "month") {
        base += if (!rule.byWeekday.isNullOrEmpty()) {
            " on " + rule.byWeekday.joinToString(", ") { entry ->
                val ordinal = ORDINAL_LABELS[entry.ordinal ?: 1] ?: "${entry.ordinal}th"
                "the $ordinal ${WEEKDAY_LABELS[entry.weekday]}"
            }
        } else {
            " on the ${ordinalDayLabel(parts(rule.anchorDateKey).third)}"
        }
    }
    if (rule.untilDateKey != null) base += " until ${formatUntilLabel(rule.untilDateKey)}"
    if (rule.count != null) base += ", ${times(rule.count)}"
    return base
}

private val WEEKDAY_FULL = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")
private val MONTH_WORDS = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
private val ORDINAL_WORDS = mapOf(1 to "first", 2 to "second", 3 to "third", 4 to "fourth", 5 to "fifth", -1 to "last")

/** A phrase guaranteed to round-trip through parseRecurrencePhrase; pre-fills the editor's Repeat field. */
fun ruleToEditablePhrase(rule: RecurrenceRule): String {
    val years = yearsOf(rule)
    var base = when {
        rule.freq == "week" && !rule.byWeekday.isNullOrEmpty() ->
            "every " + rule.byWeekday.joinToString(" and ") { WEEKDAY_FULL[it.weekday] }
        rule.freq == "month" && !rule.byWeekday.isNullOrEmpty() -> {
            val weekday = rule.byWeekday[0].weekday
            val ordinals = rule.byWeekday.joinToString(" and ") { ORDINAL_WORDS[it.ordinal ?: 1] ?: "first" }
            "every month on the $ordinals ${WEEKDAY_FULL[weekday]}"
        }
        years != null -> {
            val (_, month, day) = parts(rule.anchorDateKey)
            "${if (years == 1) "every year" else "every $years years"} on ${MONTH_WORDS[month - 1]} $day"
        }
        else -> {
            var b = if (rule.interval == 1) "every ${rule.freq}" else "every ${rule.interval} ${rule.freq}s"
            if (rule.freq == "month") b += " on the ${ordinalDayLabel(parts(rule.anchorDateKey).third)}"
            if (rule.freq == "week") b += " on ${WEEKDAY_FULL[normalizedWeekdays(rule)[0]]}"
            b
        }
    }
    if (rule.count != null) base += ", ${rule.count} times"
    else if (rule.untilDateKey != null) base += " until ${rule.untilDateKey}"
    return base
}
