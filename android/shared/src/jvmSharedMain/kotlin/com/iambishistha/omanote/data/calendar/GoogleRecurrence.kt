package com.iambishistha.omanote.data.calendar

import com.iambishistha.omanote.domain.MAX_RECURRENCE_COUNT
import com.iambishistha.omanote.domain.MAX_RECURRENCE_INTERVAL
import com.iambishistha.omanote.domain.RecurrenceRule
import com.iambishistha.omanote.domain.RecurrenceWeekday
import com.iambishistha.omanote.domain.isValidRecurrenceRule
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val DAYS = listOf("SU", "MO", "TU", "WE", "TH", "FR", "SA")
private val FREQS = mapOf("DAILY" to "day", "WEEKLY" to "week", "MONTHLY" to "month", "YEARLY" to "month")
private val BY_DAY = Regex("^([+-]?\\d+)?(SU|MO|TU|WE|TH|FR|SA)$")
private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

/** Rules that pick days in ways omanote doesn't have. Dropping one would repeat on the wrong days. */
private val UNSUPPORTED = listOf("BYSETPOS", "BYWEEKNO", "BYYEARDAY", "BYHOUR", "BYMINUTE", "BYSECOND", "BYMONTH")

/**
 * A Google event's repeat lines as omanote's rule (convex/lib/googleRecurrence.ts), or null when
 * omanote can't repeat it exactly. The web app drops what it can't map and notes it; here the event
 * comes in as one todo instead, as a pattern on the wrong days is worse than none.
 */
fun ruleFromGoogle(lines: List<String>, anchorDateKey: String, zone: ZoneId): RecurrenceRule? {
    val rrules = lines.filter { it.startsWith("RRULE:") }
    if (rrules.size != 1 || lines.any { it.startsWith("RDATE") || it.startsWith("EXRULE") }) return null
    val params = rrules.single().removePrefix("RRULE:").split(";").mapNotNull { part -> part.split("=").takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    val freq = FREQS[params["FREQ"]] ?: return null
    val yearly = params["FREQ"] == "YEARLY"
    if (UNSUPPORTED.any { it in params && !(yearly && it == "BYMONTH" && params[it]?.toIntOrNull() == anchorDateKey.substring(5, 7).toInt()) }) return null
    // "The last Monday in May" isn't a pattern omanote's editor has.
    if (yearly && "BYDAY" in params) return null
    val byWeekday = params["BYDAY"]?.split(",")?.map { entry ->
        val m = BY_DAY.find(entry) ?: return null
        val ordinal = m.groupValues[1].takeIf { it.isNotEmpty() }?.toInt()
        // "Every Monday of the month" and "every weekday, daily" aren't omanote's.
        if ((freq == "month") != (ordinal != null) || freq == "day") return null
        RecurrenceWeekday(weekday = DAYS.indexOf(m.groupValues[2]), ordinal = ordinal)
    }
    // Every other week, with Sunday among the days: which week Sunday belongs to must agree. omanote's start on Sunday.
    val interval = params["INTERVAL"]
    if (freq == "week" && interval != null && interval != "1" && byWeekday != null && byWeekday.size > 1 && byWeekday.any { it.weekday == 0 } && params["WKST"] != "SU") return null
    params["BYMONTHDAY"]?.let { if (freq != "month" || byWeekday != null || it.toIntOrNull() != anchorDateKey.substring(8, 10).toInt()) return null }
    // omanote moves the 31st to a short month's last day; Google skips that month.
    if (freq == "month" && byWeekday == null && anchorDateKey.substring(8, 10).toInt() > 28) return null
    val rule = RecurrenceRule(
        freq = freq,
        // Every year is every 12 months.
        interval = (params["INTERVAL"]?.let { it.toIntOrNull()?.takeIf { n -> n in 1..MAX_RECURRENCE_INTERVAL } ?: return null } ?: 1) * (if (yearly) 12 else 1),
        byWeekday = byWeekday,
        anchorDateKey = anchorDateKey,
        untilDateKey = params["UNTIL"]?.let { dateOf(it, zone) ?: return null },
        count = params["COUNT"]?.let { it.toIntOrNull()?.takeIf { n -> n in 1..MAX_RECURRENCE_COUNT } ?: return null },
        exceptions = lines.filter { it.startsWith("EXDATE") }.flatMap { it.substringAfter(":").split(",") }.mapNotNull { dateOf(it, zone) }.ifEmpty { null },
    )
    return rule.takeIf(::isValidRecurrenceRule)
}

/** "20261231" or "20261231T181500Z" as a day in [zone]. */
private fun dateOf(value: String, zone: ZoneId): String? = runCatching {
    if (value.endsWith("Z")) LocalDateTime.parse(value.dropLast(1), STAMP).atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDate().toString()
    else "${value.substring(0, 4)}-${value.substring(4, 6)}-${value.substring(6, 8)}".also { java.time.LocalDate.parse(it) }
}.getOrNull()

/** omanote's rule as Google's repeat lines. The event must start on the rule's first day, not the day it's next due. */
fun ruleToGoogle(rule: RecurrenceRule, time: String?, zone: ZoneId): List<String> {
    val yearly = rule.freq == "month" && rule.interval % 12 == 0 && rule.byWeekday.isNullOrEmpty() && rule.anchorDateKey.substring(8, 10).toInt() <= 28
    val parts = mutableListOf("FREQ=" + (if (yearly) "YEARLY" else FREQS.entries.first { it.value == rule.freq }.key))
    val interval = if (yearly) rule.interval / 12 else rule.interval
    if (interval > 1) parts += "INTERVAL=$interval"
    rule.byWeekday?.takeIf { it.isNotEmpty() }?.let { days -> parts += "BYDAY=" + days.joinToString(",") { "${it.ordinal ?: ""}${DAYS[it.weekday]}" } }
    // "The 31st, or the last day of a short month", which Google would otherwise skip.
    val day = rule.anchorDateKey.substring(8, 10).toInt()
    if (rule.freq == "month" && rule.byWeekday.isNullOrEmpty() && day > 28) parts += "BYMONTHDAY=" + (28..day).joinToString(",") + ";BYSETPOS=-1"
    rule.untilDateKey?.let { until ->
        // A timed event's end is a moment in UTC: the last second of that day where the todo is.
        parts += "UNTIL=" + if (time == null) until.compact() else java.time.LocalDate.parse(until).atTime(23, 59, 59).atZone(zone).withZoneSameInstant(ZoneOffset.UTC).format(STAMP) + "Z"
    }
    if (rule.freq == "week" && rule.interval > 1 && rule.byWeekday.orEmpty().let { d -> d.size > 1 && d.any { it.weekday == 0 } }) parts += "WKST=SU"
    // Google takes an end date or a count, not both; the end date is the later edit of the two.
    if (rule.untilDateKey == null) rule.count?.let { parts += "COUNT=$it" }
    val lines = mutableListOf("RRULE:" + parts.joinToString(";"))
    rule.exceptions?.takeIf { it.isNotEmpty() }?.let { days ->
        lines += if (time == null) "EXDATE;VALUE=DATE:" + days.joinToString(",") { it.compact() }
        else "EXDATE;TZID=${zone.id}:" + days.joinToString(",") { "${it.compact()}T${time.replace(":", "")}00" }
    }
    return lines
}

private fun String.compact() = replace("-", "")
