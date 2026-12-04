package com.iambishistha.omanote.domain.chrono

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * JavaScript's `Date` in local-time mode, for a faithful port of chrono-node.
 *
 * chrono's results depend on Date's exact behaviour: setters that overflow into the next
 * month or year, and local times in a DST gap moving forward. `ZonedDateTime.ofLocal`
 * resolves gaps and overlaps the same way the ECMAScript spec does.
 */
internal class JsDate(var time: Long, val zone: ZoneId) {

    private val zdt: ZonedDateTime get() = Instant.ofEpochMilli(time).atZone(zone)

    fun copy() = JsDate(time, zone)

    fun getFullYear() = zdt.year
    fun getMonth() = zdt.monthValue - 1
    fun getDate() = zdt.dayOfMonth
    fun getDay() = zdt.dayOfWeek.value % 7
    fun getHours() = zdt.hour
    fun getMinutes() = zdt.minute
    fun getSeconds() = zdt.second
    fun getMilliseconds() = zdt.nano / 1_000_000
    fun getTimezoneOffset() = -zdt.offset.totalSeconds / 60

    private fun setLocal(year: Int, month0: Int, day: Int, hour: Int, minute: Int, second: Int, ms: Int) {
        time = local(zone, year, month0, day, hour, minute, second, ms).time
    }

    fun setFullYear(y: Int) = setLocal(y, getMonth(), getDate(), getHours(), getMinutes(), getSeconds(), getMilliseconds())
    fun setMonth(m: Int) = setLocal(getFullYear(), m, getDate(), getHours(), getMinutes(), getSeconds(), getMilliseconds())
    fun setDate(d: Int) = setLocal(getFullYear(), getMonth(), d, getHours(), getMinutes(), getSeconds(), getMilliseconds())
    fun setHours(h: Int) = setLocal(getFullYear(), getMonth(), getDate(), h, getMinutes(), getSeconds(), getMilliseconds())
    fun setMinutes(m: Int) = setLocal(getFullYear(), getMonth(), getDate(), getHours(), m, getSeconds(), getMilliseconds())
    fun setSeconds(s: Int) = setLocal(getFullYear(), getMonth(), getDate(), getHours(), getMinutes(), s, getMilliseconds())
    fun setMilliseconds(ms: Int) = setLocal(getFullYear(), getMonth(), getDate(), getHours(), getMinutes(), getSeconds(), ms)

    fun toZonedDateTime(): ZonedDateTime = zdt

    companion object {
        /** `new Date(year, month0, day, h, m, s, ms)`: every field may overflow, as in JavaScript. */
        fun local(zone: ZoneId, year: Int, month0: Int, day: Int, hour: Int = 0, minute: Int = 0, second: Int = 0, ms: Int = 0): JsDate {
            val ldt = LocalDate.of(year + Math.floorDiv(month0, 12), Math.floorMod(month0, 12) + 1, 1)
                .plusDays(day - 1L)
                .atStartOfDay()
                .plusHours(hour.toLong())
                .plusMinutes(minute.toLong())
                .plusSeconds(second.toLong())
                .plusNanos(ms * 1_000_000L)
            return JsDate(ZonedDateTime.ofLocal(ldt, zone, null).toInstant().toEpochMilli(), zone)
        }
    }
}
