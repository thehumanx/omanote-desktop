package com.iambishistha.omanote.domain.chrono

/** Port of chrono-node 2.9.0 results.js (MIT, Wanasit Tanakitrungruang). */

internal object Meridiem {
    const val AM = 0
    const val PM = 1
}

internal class Reference(val instant: JsDate, private val timezoneOffset: Int? = null) {
    fun dateWithAdjustedTimezone(): JsDate {
        val date = instant.copy()
        if (timezoneOffset != null) date.setMinutes(date.getMinutes() - systemTimezoneAdjustmentMinute(instant))
        return date
    }

    fun systemTimezoneAdjustmentMinute(date: JsDate?, overrideTimezoneOffset: Int? = null): Int {
        val d = if (date == null || date.time < 0) JsDate(System.currentTimeMillis(), instant.zone) else date
        val current = -d.getTimezoneOffset()
        val target = overrideTimezoneOffset ?: timezoneOffset ?: current
        return current - target
    }

    fun timezoneOffset(): Int = timezoneOffset ?: -instant.getTimezoneOffset()

    companion object {
        fun fromDate(date: JsDate) = Reference(date)
    }
}

/** chrono's ParsingComponents: known and implied date-time values. */
internal class Components(val reference: Reference, known: Map<String, Int>? = null) {
    var knownValues = LinkedHashMap<String, Int>()
    var impliedValues = LinkedHashMap<String, Int>()

    init {
        known?.let { knownValues.putAll(it) }
        val date = reference.dateWithAdjustedTimezone()
        imply("day", date.getDate())
        imply("month", date.getMonth() + 1)
        imply("year", date.getFullYear())
        imply("hour", 12)
        imply("minute", 0)
        imply("second", 0)
        imply("millisecond", 0)
    }

    fun get(component: String): Int? = knownValues[component] ?: impliedValues[component]

    fun isCertain(component: String) = component in knownValues

    fun certainComponents(): List<String> = knownValues.keys.toList()

    fun imply(component: String, value: Int): Components {
        if (component in knownValues) return this
        impliedValues[component] = value
        return this
    }

    fun assign(component: String, value: Int): Components {
        knownValues[component] = value
        impliedValues.remove(component)
        return this
    }

    fun delete(vararg components: String) {
        for (c in components) {
            knownValues.remove(c)
            impliedValues.remove(c)
        }
    }

    fun addDurationAsImplied(duration: Map<String, Double>): Components {
        val date = addDuration(dateWithoutTimezoneAdjustment(), duration)
        if ("day" in duration || "week" in duration || "month" in duration || "year" in duration) {
            delete("day", "weekday", "month", "year")
            imply("day", date.getDate())
            imply("weekday", date.getDay())
            imply("month", date.getMonth() + 1)
            imply("year", date.getFullYear())
        }
        if ("second" in duration || "minute" in duration || "hour" in duration) {
            delete("second", "minute", "hour")
            imply("second", date.getSeconds())
            imply("minute", date.getMinutes())
            imply("hour", date.getHours())
        }
        return this
    }

    fun clone(): Components {
        val c = Components(reference)
        c.knownValues = LinkedHashMap(knownValues)
        c.impliedValues = LinkedHashMap(impliedValues)
        return c
    }

    fun isOnlyDate() = !isCertain("hour") && !isCertain("minute") && !isCertain("second")

    fun isOnlyTime() = !isCertain("weekday") && !isCertain("day") && !isCertain("month") && !isCertain("year")

    fun isOnlyWeekdayComponent() = isCertain("weekday") && !isCertain("day") && !isCertain("month")

    fun isDateWithUnknownYear() = isCertain("month") && !isCertain("year")

    fun isValidDate(): Boolean {
        val date = dateWithoutTimezoneAdjustment()
        if (date.getFullYear() != get("year")) return false
        if (date.getMonth() != get("month")!! - 1) return false
        if (date.getDate() != get("day")) return false
        if (get("hour") != null && date.getHours() != get("hour")) return false
        if (get("minute") != null && date.getMinutes() != get("minute")) return false
        return true
    }

    fun date(): JsDate {
        val date = dateWithoutTimezoneAdjustment()
        val adjustment = reference.systemTimezoneAdjustmentMinute(date, get("timezoneOffset"))
        return JsDate(date.time + adjustment * 60_000L, date.zone)
    }

    fun dateWithoutTimezoneAdjustment(): JsDate {
        val date = JsDate.local(
            reference.instant.zone,
            get("year")!!, get("month")!! - 1, get("day")!!,
            get("hour")!!, get("minute")!!, get("second")!!, get("millisecond")!!,
        )
        date.setFullYear(get("year")!!)
        return date
    }

    companion object {
        fun createRelativeFromReference(reference: Reference, duration: Map<String, Double> = mapOf("day" to 0.0, "second" to 0.0, "millisecond" to 0.0)): Components {
            val date = addDuration(reference.dateWithAdjustedTimezone(), duration)
            val c = Components(reference)
            if ("hour" in duration || "minute" in duration || "second" in duration || "millisecond" in duration) {
                assignSimilarTime(c, date)
                assignSimilarDate(c, date)
                c.assign("timezoneOffset", reference.timezoneOffset())
            } else {
                implySimilarTime(c, date)
                c.imply("timezoneOffset", reference.timezoneOffset())
                when {
                    "day" in duration -> {
                        c.assign("day", date.getDate()); c.assign("month", date.getMonth() + 1)
                        c.assign("year", date.getFullYear()); c.assign("weekday", date.getDay())
                    }
                    "week" in duration -> {
                        c.assign("day", date.getDate()); c.assign("month", date.getMonth() + 1)
                        c.assign("year", date.getFullYear()); c.imply("weekday", date.getDay())
                    }
                    else -> {
                        c.imply("day", date.getDate())
                        if ("month" in duration) {
                            c.assign("month", date.getMonth() + 1); c.assign("year", date.getFullYear())
                        } else {
                            c.imply("month", date.getMonth() + 1)
                            if ("year" in duration) c.assign("year", date.getFullYear()) else c.imply("year", date.getFullYear())
                        }
                    }
                }
            }
            return c
        }
    }
}

internal class Result(val reference: Reference, var index: Int, var text: String, start: Components? = null, var end: Components? = null) {
    var start: Components = start ?: Components(reference)
    val refDate: JsDate get() = reference.instant

    fun clone(): Result = Result(reference, index, text, start.clone(), end?.clone())
}
