package com.iambishistha.omanote.domain

import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

/**
 * The one line an empty day shows under its heading. Only the very first teaches; after that it
 * says what you're looking at: today, a past day (nothing was saved) or a future one (nothing planned).
 */
fun emptyDayLine(day: String, today: String, everSaved: Boolean): String = when {
    day == today && !everSaved -> "Nothing here yet. Tap the bar below to add your first thought."
    day == today -> "Nothing for today yet."
    day < today -> "Nothing saved on ${fromDateKey(day).format(DAY)}."
    else -> "Nothing planned for ${fromDateKey(day).format(DAY)}. Add a todo or event for that day."
}
