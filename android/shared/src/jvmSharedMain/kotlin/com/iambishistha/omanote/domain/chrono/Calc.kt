package com.iambishistha.omanote.domain.chrono

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Port of chrono-node 2.9.0 calculation and utils modules, common/casualReferences.js and the
 * timezone lookup (MIT, Wanasit Tanakitrungruang).
 */

private fun jsRound(x: Double): Int = floor(x + 0.5).roundToLong().toInt()

// ------------------------------------------------------------------ duration.js

internal fun addDuration(ref: JsDate, durationIn: Map<String, Double>): JsDate {
    val date = ref.copy()
    val d = LinkedHashMap(durationIn)
    for ((alias, unit) in listOf("y" to "year", "mo" to "month", "M" to "month", "w" to "week", "d" to "day", "h" to "hour", "m" to "minute", "s" to "second", "ms" to "millisecond")) {
        val v = d[alias]
        if (v != null && v != 0.0) {
            d[unit] = v
            d.remove(alias)
        }
    }
    d["year"]?.let { year ->
        val f = floor(year)
        date.setFullYear(date.getFullYear() + f.toInt())
        val rest = year - f
        if (rest > 0) d["month"] = (d["month"] ?: 0.0) + rest * 12
    }
    d["quarter"]?.let { q -> date.setMonth(date.getMonth() + floor(q).toInt() * 3) }
    d["month"]?.let { month ->
        val f = floor(month)
        date.setMonth(date.getMonth() + f.toInt())
        val rest = month - f
        if (rest > 0) d["week"] = (d["week"] ?: 0.0) + rest * 4
    }
    d["week"]?.let { week ->
        val f = floor(week)
        date.setDate(date.getDate() + f.toInt() * 7)
        val rest = week - f
        if (rest > 0) d["day"] = (d["day"] ?: 0.0) + jsRound(rest * 7)
    }
    d["day"]?.let { day ->
        val f = floor(day)
        date.setDate(date.getDate() + f.toInt())
        val rest = day - f
        if (rest > 0) d["hour"] = (d["hour"] ?: 0.0) + jsRound(rest * 24)
    }
    d["hour"]?.let { hour ->
        val f = floor(hour)
        date.setHours(date.getHours() + f.toInt())
        val rest = hour - f
        if (rest > 0) d["minute"] = (d["minute"] ?: 0.0) + jsRound(rest * 60)
    }
    d["minute"]?.let { minute ->
        val f = floor(minute)
        date.setMinutes(date.getMinutes() + f.toInt())
        val rest = minute - f
        if (rest > 0) d["second"] = (d["second"] ?: 0.0) + jsRound(rest * 60)
    }
    d["second"]?.let { second ->
        val f = floor(second)
        date.setSeconds(date.getSeconds() + f.toInt())
        val rest = second - f
        if (rest > 0) d["millisecond"] = (d["millisecond"] ?: 0.0) + jsRound(rest * 1000)
    }
    d["millisecond"]?.let { ms -> date.setMilliseconds(date.getMilliseconds() + floor(ms).toInt()) }
    return date
}

internal fun reverseDuration(duration: Map<String, Double>): Map<String, Double> =
    duration.mapValuesTo(LinkedHashMap()) { -it.value }

// ------------------------------------------------------------------ utils/dates.js

internal fun assignSimilarDate(c: Components, target: JsDate) {
    c.assign("day", target.getDate()); c.assign("month", target.getMonth() + 1); c.assign("year", target.getFullYear())
}

internal fun assignSimilarTime(c: Components, target: JsDate) {
    c.assign("hour", target.getHours()); c.assign("minute", target.getMinutes())
    c.assign("second", target.getSeconds()); c.assign("millisecond", target.getMilliseconds())
    c.assign("meridiem", if (target.getHours() < 12) Meridiem.AM else Meridiem.PM)
}

internal fun implySimilarDate(c: Components, target: JsDate) {
    c.imply("day", target.getDate()); c.imply("month", target.getMonth() + 1); c.imply("year", target.getFullYear())
}

internal fun implySimilarTime(c: Components, target: JsDate) {
    c.imply("hour", target.getHours()); c.imply("minute", target.getMinutes())
    c.imply("second", target.getSeconds()); c.imply("millisecond", target.getMilliseconds())
    c.imply("meridiem", if (target.getHours() < 12) Meridiem.AM else Meridiem.PM)
}

// ------------------------------------------------------------------ weekdays.js

internal fun createParsingComponentsAtWeekday(reference: Reference, weekday: Int, modifier: String?): Components {
    val refDate = reference.dateWithAdjustedTimezone()
    val days = getDaysToWeekday(refDate, weekday, modifier)
    val c = Components(reference).addDurationAsImplied(mapOf("day" to days.toDouble()))
    c.assign("weekday", weekday)
    return c
}

private fun getDaysToWeekday(refDate: JsDate, weekday: Int, modifier: String?): Int {
    val refWeekday = refDate.getDay()
    when (modifier) {
        "this" -> return getDaysForwardToWeekday(refDate, weekday)
        "last" -> return getBackwardDaysToWeekday(refDate, weekday)
        "next" -> {
            if (refWeekday == 0) return if (weekday == 0) 7 else weekday
            if (refWeekday == 6) {
                if (weekday == 6) return 7
                if (weekday == 0) return 8
                return 1 + weekday
            }
            return if (weekday < refWeekday && weekday != 0) getDaysForwardToWeekday(refDate, weekday)
            else getDaysForwardToWeekday(refDate, weekday) + 7
        }
    }
    val backward = getBackwardDaysToWeekday(refDate, weekday)
    val forward = getDaysForwardToWeekday(refDate, weekday)
    return if (forward < -backward) forward else backward
}

private fun getDaysForwardToWeekday(refDate: JsDate, weekday: Int): Int {
    var c = weekday - refDate.getDay()
    if (c < 0) c += 7
    return c
}

private fun getBackwardDaysToWeekday(refDate: JsDate, weekday: Int): Int {
    var c = weekday - refDate.getDay()
    if (c >= 0) c -= 7
    return c
}

// ------------------------------------------------------------------ years.js

internal fun findMostLikelyADYear(yearNumber: Int): Int =
    if (yearNumber < 100) (if (yearNumber > 50) yearNumber + 1900 else yearNumber + 2000) else yearNumber

internal fun findYearClosestToRef(refDate: JsDate, day: Int, month: Int): Int {
    var date = refDate.copy()
    date.setMonth(month - 1)
    date.setDate(day)
    val nextYear = addDuration(date, mapOf("year" to 1.0))
    val lastYear = addDuration(date, mapOf("year" to -1.0))
    if (abs(nextYear.time - refDate.time) < abs(date.time - refDate.time)) date = nextYear
    else if (abs(lastYear.time - refDate.time) < abs(date.time - refDate.time)) date = lastYear
    return date.getFullYear()
}

// ------------------------------------------------------------------ mergingCalculation.js

internal fun mergeDateTimeResult(dateResult: Result, timeResult: Result): Result {
    val result = dateResult.clone()
    result.start = mergeDateTimeComponent(dateResult.start, timeResult.start)
    if (dateResult.end != null || timeResult.end != null) {
        val endDate = dateResult.end ?: dateResult.start
        val endTime = timeResult.end ?: timeResult.start
        val endDateTime = mergeDateTimeComponent(endDate, endTime)
        if (dateResult.end == null && endDateTime.date().time < result.start.date().time) {
            val nextDay = JsDate(endDateTime.date().time, endDateTime.reference.instant.zone)
            nextDay.setDate(nextDay.getDate() + 1)
            if (endDateTime.isCertain("day")) assignSimilarDate(endDateTime, nextDay) else implySimilarDate(endDateTime, nextDay)
        }
        result.end = endDateTime
    }
    return result
}

internal fun mergeDateTimeComponent(dateComponent: Components, timeComponent: Components): Components {
    val dt = dateComponent.clone()
    if (timeComponent.isCertain("hour")) {
        dt.assign("hour", timeComponent.get("hour")!!)
        dt.assign("minute", timeComponent.get("minute")!!)
        if (timeComponent.isCertain("second")) {
            dt.assign("second", timeComponent.get("second")!!)
            if (timeComponent.isCertain("millisecond")) dt.assign("millisecond", timeComponent.get("millisecond")!!)
            else dt.imply("millisecond", timeComponent.get("millisecond")!!)
        } else {
            dt.imply("second", timeComponent.get("second")!!)
            dt.imply("millisecond", timeComponent.get("millisecond")!!)
        }
    } else {
        dt.imply("hour", timeComponent.get("hour")!!)
        dt.imply("minute", timeComponent.get("minute")!!)
        dt.imply("second", timeComponent.get("second")!!)
        dt.imply("millisecond", timeComponent.get("millisecond")!!)
    }
    if (timeComponent.isCertain("timezoneOffset")) dt.assign("timezoneOffset", timeComponent.get("timezoneOffset")!!)
    if (timeComponent.isCertain("meridiem")) {
        dt.assign("meridiem", timeComponent.get("meridiem")!!)
    } else if (timeComponent.get("meridiem") != null && dt.get("meridiem") == null) {
        dt.imply("meridiem", timeComponent.get("meridiem")!!)
    }
    if (dt.get("meridiem") == Meridiem.PM && dt.get("hour")!! < 12) {
        if (timeComponent.isCertain("hour")) dt.assign("hour", dt.get("hour")!! + 12) else dt.imply("hour", dt.get("hour")!! + 12)
    }
    return dt
}

// ------------------------------------------------------------------ casualReferences.js

internal object Casual {
    fun now(reference: Reference): Components {
        val target = reference.dateWithAdjustedTimezone()
        val c = Components(reference, emptyMap())
        assignSimilarDate(c, target); assignSimilarTime(c, target)
        c.assign("timezoneOffset", reference.timezoneOffset())
        return c
    }

    fun today(reference: Reference): Components {
        val target = reference.dateWithAdjustedTimezone()
        val c = Components(reference, emptyMap())
        assignSimilarDate(c, target); implySimilarTime(c, target)
        c.delete("meridiem")
        return c
    }

    fun theDayAfter(reference: Reference, nDays: Int): Components {
        val target = reference.dateWithAdjustedTimezone()
        val c = Components(reference, emptyMap())
        val newDate = target.copy()
        newDate.setDate(newDate.getDate() + nDays)
        assignSimilarDate(c, newDate); implySimilarTime(c, newDate)
        c.delete("meridiem")
        return c
    }

    fun tonight(reference: Reference, implyHour: Int = 22): Components {
        val target = reference.dateWithAdjustedTimezone()
        val c = Components(reference, emptyMap())
        assignSimilarDate(c, target)
        c.imply("hour", implyHour); c.imply("meridiem", Meridiem.PM)
        return c
    }

    fun evening(reference: Reference, implyHour: Int = 20): Components =
        Components(reference, emptyMap()).imply("meridiem", Meridiem.PM).imply("hour", implyHour)

    fun midnight(reference: Reference): Components {
        val c = Components(reference, emptyMap())
        if (reference.dateWithAdjustedTimezone().getHours() > 2) c.addDurationAsImplied(mapOf("day" to 1.0))
        c.assign("hour", 0); c.imply("minute", 0); c.imply("second", 0); c.imply("millisecond", 0)
        return c
    }

    fun morning(reference: Reference, implyHour: Int = 6): Components =
        Components(reference, emptyMap()).imply("meridiem", Meridiem.AM).imply("hour", implyHour)
            .imply("minute", 0).imply("second", 0).imply("millisecond", 0)

    fun afternoon(reference: Reference, implyHour: Int = 15): Components =
        Components(reference, emptyMap()).imply("meridiem", Meridiem.PM).imply("hour", implyHour)
            .imply("minute", 0).imply("second", 0).imply("millisecond", 0)

    fun noon(reference: Reference): Components =
        Components(reference, emptyMap()).imply("meridiem", Meridiem.AM).assign("hour", 12)
            .imply("minute", 0).imply("second", 0).imply("millisecond", 0)
}

// ------------------------------------------------------------------ timezone.js

internal enum class DstRule { US, EU }

internal data class DstZone(val nonDst: Int, val dst: Int, val rule: DstRule)

private fun nthWeekdayOfMonth(zone: java.time.ZoneId, year: Int, month: Int, weekday: Int, n: Int, hour: Int): JsDate {
    var dayOfMonth = 0
    var i = 0
    while (i < n) {
        dayOfMonth++
        if (JsDate.local(zone, year, month - 1, dayOfMonth).getDay() == weekday) i++
    }
    return JsDate.local(zone, year, month - 1, dayOfMonth, hour)
}

private fun lastWeekdayOfMonth(zone: java.time.ZoneId, year: Int, month: Int, weekday: Int, hour: Int): JsDate {
    val oneIndexed = if (weekday == 0) 7 else weekday
    val date = JsDate.local(zone, year, month - 1 + 1, 1, 12)
    val firstNext = if (date.getDay() == 0) 7 else date.getDay()
    val diff = when {
        firstNext == oneIndexed -> 7
        firstNext < oneIndexed -> 7 + firstNext - oneIndexed
        else -> firstNext - oneIndexed
    }
    date.setDate(date.getDate() - diff)
    return JsDate.local(zone, year, month - 1, date.getDate(), hour)
}

internal fun toTimezoneOffset(abbr: String, date: JsDate?): Int? {
    ChronoTimezones.FIXED[abbr]?.let { return it }
    val z = ChronoTimezones.DST[abbr] ?: return null
    if (date == null) return null
    val y = date.getFullYear()
    val (start, end) = when (z.rule) {
        DstRule.US -> nthWeekdayOfMonth(date.zone, y, 3, 0, 2, 2) to nthWeekdayOfMonth(date.zone, y, 11, 0, 1, 2)
        DstRule.EU -> lastWeekdayOfMonth(date.zone, y, 3, 0, 2) to lastWeekdayOfMonth(date.zone, y, 10, 0, 3)
    }
    return if (date.time > start.time && date.time <= end.time) z.dst else z.nonDst
}

// ------------------------------------------------------------------ utils/pattern.js

internal fun matchAnyPattern(keys: Collection<String>): String =
    "(?:" + keys.sortedByDescending { it.length }.joinToString("|").replace(".", "\\.") + ")"

internal fun repeatedTimeunitPattern(prefix: String, single: String, connector: String): String {
    val noCapture = single.replace(Regex("""\((?!\?)"""), "(?:")
    return "$prefix$noCapture(?:$connector$noCapture){0,10}"
}
