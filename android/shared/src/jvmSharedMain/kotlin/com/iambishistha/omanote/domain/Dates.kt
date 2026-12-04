package com.iambishistha.omanote.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Port of packages/shared/src/dates.ts.
 *
 * The web passes JavaScript `Date`s that stand for a calendar day in local time
 * (`fromDateKey` returns noon). Here a day is a `LocalDate`, and the one place an
 * instant becomes a day takes the zone explicitly.
 */
typealias DateKey = String

private val WEEKDAY_MONTH_DAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

fun toDateKey(date: LocalDate): DateKey = date.toString()

fun toDateKey(epochMillis: Long, zone: ZoneId): DateKey =
    toDateKey(Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate())

fun fromDateKey(dateKey: DateKey): LocalDate = LocalDate.parse(dateKey)

fun formatLongDate(date: LocalDate): String = date.format(WEEKDAY_MONTH_DAY)

fun formatTimeLabel(input: String?, fallbackDate: LocalDate? = null): String {
    if (input.isNullOrEmpty()) return ""
    val parts = input.split(":")
    val hour = parts[0].toIntOrNull() ?: return input
    val minute = (parts.getOrNull(1) ?: "00").toIntOrNull() ?: return input
    val minutes = if (minute == 0) "" else ":" + minute.toString().padStart(2, '0')
    val suffix = if (hour >= 12) "PM" else "AM"
    val normalized = if (hour % 12 == 0) 12 else hour % 12
    val time = "$normalized$minutes$suffix"
    return if (fallbackDate == null) time else "$time, ${formatLongDate(fallbackDate)}"
}

fun daysBetweenKeys(fromKey: DateKey, toKey: DateKey): Int =
    ChronoUnit.DAYS.between(fromDateKey(fromKey), fromDateKey(toKey)).toInt()
