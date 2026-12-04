package com.iambishistha.omanote.domain

import java.time.ZoneId

/**
 * When a todo's reminder should next go off. Ported from the web's ReminderMonitor (which
 * fires while the app is open) and the server's markFiredBySystem (which books the next
 * slot of a repeating reminder or series). Pure: the alarm layer books what this returns.
 */
data class ReminderFire(
    val atMillis: Long,
    /** The series occurrence (or the due date) this fire is for; Done completes this one. */
    val occurrenceDateKey: String,
    val slotKey: String,
)

/** A one-shot reminder this far past its trigger is stale and never fires (laptop-asleep grace on the web). */
const val STALE_REMINDER_THRESHOLD_MS = 5 * 60 * 1000L

private const val MAX_SERIES_STEPS = 1000

fun nextReminderFire(todo: Todo, now: Long, zone: ZoneId, leadMinutes: Int): ReminderFire? {
    if (todo.deletedAt != null || todo.status != "open") return null
    val due = todo.dueDateKey ?: return null
    val time = todo.dueTime ?: return null
    val fired = todo.reminderFiredAt
    fun trigger(dateKey: String) = combineDateKeyAndTime(dateKey, time, zone).toInstant().toEpochMilli() - leadMinutes * 60_000L
    fun unfired(t: Long) = fired == null || fired < t

    val every = todo.reminderEveryMinutes
    val until = todo.reminderUntil
    if (every != null && until != null) {
        // "every 30 minutes for 6 hours": one slot after another until the window closes.
        val start = trigger(due)
        // The window has closed, but some phones hold alarms back: its last slot may still be
        // arriving, and fires within the stale grace.
        if (now > until && now - until > STALE_REMINDER_THRESHOLD_MS) return null
        if (now < start) return ReminderFire(start, due, "${todo.id}:repeat:$start")
        val everyMs = every * 60_000L
        // After a gap (phone off, reboot) only the latest elapsed slot fires, never each missed one.
        val latest = start + (minOf(now, until) - start) / everyMs * everyMs
        val lateForClosedWindow = now > until && now - latest > STALE_REMINDER_THRESHOLD_MS
        val slot = if (unfired(latest) && !lateForClosedWindow) latest else latest + everyMs
        if (slot > until) return null
        return ReminderFire(slot, due, "${todo.id}:repeat:$slot")
    }

    val rule = todo.recurrence
    if (rule != null) {
        // A series fires once per occurrence, whether or not earlier ones were ticked.
        val today = toDateKey(now, zone)
        val yesterday = addDaysToDateKey(today, -1)
        var date = nextOccurrenceOnOrAfter(rule, if (due > yesterday) due else yesterday)
        var steps = 0
        while (date != null && steps++ < MAX_SERIES_STEPS) {
            val t = trigger(date)
            if (t >= now - STALE_REMINDER_THRESHOLD_MS && unfired(t)) return ReminderFire(t, date, "${todo.id}:$date:$time")
            date = nextOccurrenceOnOrAfter(rule, addDaysToDateKey(date, 1))
        }
        return null
    }

    if (fired != null) return null
    val t = trigger(due)
    if (now - t > STALE_REMINDER_THRESHOLD_MS) return null
    return ReminderFire(t, due, "${todo.id}:$due:$time")
}
