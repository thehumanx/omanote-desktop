package com.iambishistha.omanote.ui.events

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Port of events/event-format.ts. */
private val CLOCK = DateTimeFormatter.ofPattern("h:mma", Locale.US)

private fun compact(t: LocalTime) = CLOCK.format(t).replace(":00", "")

/** formatEventTime: "9AM", "10:30PM". */
fun formatEventTime(timestamp: Long, zone: ZoneId): String = compact(Instant.ofEpochMilli(timestamp).atZone(zone).toLocalTime())

/** A todo's "HH:mm" due time the same way. */
fun formatTodoDueTime(time: String): String = runCatching { compact(LocalTime.parse(time)) }.getOrDefault(time)

/** formatDateLabel: "Today", else "Mon, Nov 9". */
fun formatDateLabel(dateKey: String, todayKey: String): String {
    if (dateKey == todayKey) return "Today"
    return DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US).format(LocalDate.parse(dateKey))
}
