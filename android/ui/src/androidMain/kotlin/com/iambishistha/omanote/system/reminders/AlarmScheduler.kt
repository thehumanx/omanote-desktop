package com.iambishistha.omanote.system.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.iambishistha.omanote.data.calendar.zoneOf
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.todo.ReminderSync
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.LATE_REMINDER_SYNC_WAIT_MS
import com.iambishistha.omanote.domain.ReminderFire
import com.iambishistha.omanote.domain.ReminderPrefs
import com.iambishistha.omanote.domain.nextReminderFire

/**
 * Turns `nextReminderFire` into AlarmManager alarms: one per todo, replaced whenever the
 * todo changes. Exact alarms fire in Doze; without the user's exact-alarm grant
 * (Android 14+) reminders fall back to inexact ones that may arrive a few minutes late.
 */
class AlarmScheduler(
    private val context: Context,
    private val db: OmanoteDb,
    private val prefs: () -> ReminderPrefs,
    private val clock: Clock,
) : com.iambishistha.omanote.AppReminders {
    private val alarms get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override suspend fun sync(todoIds: Collection<String>) {
        val paired = db.sync().peers().isNotEmpty()
        for (id in todoIds) {
            val todo = db.todos().get(id)?.row
            val fire = todo?.let { nextReminderFire(it, clock.now(), db.zoneOf(id, clock.zone), prefs().leadMinutes) }
            if (fire == null) cancel(id) else book(id, fire, if (fire.isLate(clock.now()) && paired) clock.now() + LATE_REMINDER_SYNC_WAIT_MS else fire.atMillis)
        }
    }

    /** After a reboot, an app update, or a clock or time-zone change: book every open reminder again. */
    override suspend fun rescheduleAll() = sync(db.todos().openWithDueTime().map { it.row.id })

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    private fun book(todoId: String, fire: ReminderFire, at: Long) {
        val intent = alarmIntent(todoId)
            .putExtra(ReminderReceiver.EXTRA_OCCURRENCE, fire.occurrenceDateKey)
            .putExtra(ReminderReceiver.EXTRA_SLOT, fire.slotKey)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Exact when allowed; if the permission is taken back between the check and the call,
        // Android throws, and the reminder falls back to an inexact alarm.
        val exact = canScheduleExact() && runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }.isSuccess
        if (!exact) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    private fun cancel(todoId: String) {
        val pending = PendingIntent.getBroadcast(context, 0, alarmIntent(todoId), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        alarms.cancel(pending)
        pending.cancel()
    }

    /** The data URI makes each todo's PendingIntent distinct, so booking again replaces the old alarm. */
    private fun alarmIntent(todoId: String) = Intent(context, ReminderReceiver::class.java)
        .setData(Uri.parse("omanote://reminder/${Uri.encode(todoId)}"))
        .putExtra(ReminderReceiver.EXTRA_TODO_ID, todoId)
}
