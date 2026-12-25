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
) {
    /** Missed when it was due (omanote closed, the phone off): it shows now, saying when it was for. */
    fun isLate(now: Long) = now - atMillis > STALE_REMINDER_THRESHOLD_MS
}

/** A reminder this far past its trigger is late. */
const val STALE_REMINDER_THRESHOLD_MS = 5 * 60 * 1000L

/** A late reminder older than this isn't worth showing: the todo itself is on the canvas as overdue. */
const val LATE_REMINDER_LIMIT_MS = 7 * 86_400_000L

/**
 * How long a late reminder waits on a device that's paired: another one may have shown it already,
 * and says so in the first sync.
 */
const val LATE_REMINDER_SYNC_WAIT_MS = 30_000L

/**
 * Whether a reminder missed at [at] should still show. Not when the todo was written or changed
 * after that ("gym at 6am", typed at 2pm): then nothing was missed.
 */
private fun wasMissed(todo: Todo, at: Long, now: Long) = todo.updatedAt in 1 until at && now - at in 0..LATE_REMINDER_LIMIT_MS

/** The notification's title: "Reminder", or for a late one "Reminder from yesterday 3PM". */
fun reminderTitle(fire: ReminderFire, todo: Todo, now: Long, zone: ZoneId): String = when {
    !fire.isLate(now) -> "Reminder"
    fire.occurrenceDateKey == toDateKey(now, zone) -> "Reminder from ${formatTimeLabel(todo.dueTime)}"
    else -> "Reminder from ${formatNaturalLanguageDueInput(fire.occurrenceDateKey, todo.dueTime, now, zone)}"
}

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
        // The latest one, if it was missed; never each missed one before it.
        val latest = previousOccurrenceOnOrBefore(rule, today)?.let { if (trigger(it) <= now) it else previousOccurrenceOnOrBefore(rule, addDaysToDateKey(it, -1)) }
        if (latest != null && latest >= due && unfired(trigger(latest)) && wasMissed(todo, trigger(latest), now)) {
            return ReminderFire(trigger(latest), latest, "${todo.id}:$latest:$time")
        }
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
    if (now - t > STALE_REMINDER_THRESHOLD_MS && !wasMissed(todo, t, now)) return null
    return ReminderFire(t, due, "${todo.id}:$due:$time")
}
