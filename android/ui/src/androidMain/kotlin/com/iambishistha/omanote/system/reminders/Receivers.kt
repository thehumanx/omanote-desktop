package com.iambishistha.omanote.system.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.domain.nextReminderFire
import com.iambishistha.omanote.domain.reminderTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Runs a receiver's work off the main thread while keeping the broadcast alive until it finishes. */
private fun BroadcastReceiver.work(block: suspend () -> Unit) {
    // Null when onReceive is called directly rather than by the system (tests).
    val pending: BroadcastReceiver.PendingResult? = goAsync()
    receiverScope.launch {
        try {
            block()
        } catch (_: ActionError) {
            // The todo changed or went away since the notification was posted.
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Anything else (a refused alarm, a database error) is logged, never a background crash;
            // the next app start books every reminder again.
            android.util.Log.w("omanote", "Reminder work failed", e)
        } finally {
            pending?.finish()
        }
    }
}

/** An alarm went off: check the todo still wants this reminder, post it, and book the next one. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val todoId = intent.getStringExtra(EXTRA_TODO_ID) ?: return
        val slot = intent.getStringExtra(EXTRA_SLOT)
        val host = context.reminderHost
        work {
            val todo = host.todoActions.todo(todoId)
            val prefs = host.reminderPrefs
            val clock = host.todoActions.clock
            val zone = host.todoActions.zoneOf(todoId)
            val due = todo?.let { nextReminderFire(it, clock.now(), zone, prefs.leadMinutes) }
            if (todo == null || due == null || due.slotKey != slot || due.atMillis > clock.now()) {
                // Ticked, edited or deleted since this alarm was booked: book whatever it wants now.
                host.alarmScheduler.sync(listOf(todoId))
                return@work
            }
            ReminderNotifications.post(context, reminderTitle(due, todo, clock.now(), zone), todo, due.occurrenceDateKey, prefs.snoozeMinutes)
            host.todoActions.markFired(todoId)
        }
    }

    companion object {
        const val EXTRA_TODO_ID = "com.iambishistha.omanote.TODO_ID"
        const val EXTRA_OCCURRENCE = "com.iambishistha.omanote.OCCURRENCE"
        const val EXTRA_SLOT = "com.iambishistha.omanote.SLOT"
    }
}

/** Done, Snooze and Dismiss on a reminder notification. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val todoId = intent.getStringExtra(ReminderReceiver.EXTRA_TODO_ID) ?: return
        val occurrence = intent.getStringExtra(ReminderReceiver.EXTRA_OCCURRENCE)
        val host = context.reminderHost
        ReminderNotifications.cancel(context, todoId)
        work {
            val todo = host.todoActions.todo(todoId) ?: return@work
            when (intent.action) {
                ACTION_DONE -> when {
                    todo.recurrence != null && occurrence != null -> host.todoActions.completeOccurrence(todoId, occurrence)
                    todo.status == "open" -> host.todoActions.toggle(todoId)
                }
                ACTION_SNOOZE -> host.todoActions.snooze(todoId, host.reminderPrefs.snoozeMinutes)
                ACTION_DISMISS -> host.todoActions.dismiss(todoId)
            }
        }
    }

    companion object {
        const val ACTION_DONE = "com.iambishistha.omanote.REMINDER_DONE"
        const val ACTION_SNOOZE = "com.iambishistha.omanote.REMINDER_SNOOZE"
        const val ACTION_DISMISS = "com.iambishistha.omanote.REMINDER_DISMISS"
    }
}

/** Alarms don't survive a reboot or an update, and a clock or zone change moves every due time. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val host = context.reminderHost
        work { host.alarmScheduler.rescheduleAll() }
    }

    companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
