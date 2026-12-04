package com.iambishistha.omanote.domain

import java.time.LocalTime

private val CLOCK = Regex("""^(\d{1,2})(?:[:.](\d{2}))?\s*([ap])\.?m?\.?$|^(\d{1,2})(?:[:.](\d{2}))?$""", RegexOption.IGNORE_CASE)

/**
 * A time as people type it in the event editor: "9:30", "09:30", "9.30", "21:05", "9", "9pm",
 * "9:30 am". Null when it isn't one, so the editor can say so instead of keeping the old time.
 */
fun parseEventTime(text: String): LocalTime? {
    val m = CLOCK.matchEntire(text.trim()) ?: return null
    val meridiem = m.groupValues[3].lowercase()
    val hour = (m.groupValues[1].ifEmpty { m.groupValues[4] }).toIntOrNull() ?: return null
    val minute = (m.groupValues[2].ifEmpty { m.groupValues[5] }).ifEmpty { "0" }.toInt()
    if (minute > 59) return null
    val h24 = when (meridiem) {
        "a" -> if (hour !in 1..12) return null else hour % 12
        "p" -> if (hour !in 1..12) return null else hour % 12 + 12
        else -> if (hour > 23) return null else hour
    }
    return LocalTime.of(h24, minute)
}
