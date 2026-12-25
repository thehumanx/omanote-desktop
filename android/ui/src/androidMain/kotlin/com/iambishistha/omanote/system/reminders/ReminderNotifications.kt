package com.iambishistha.omanote.system.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.iambishistha.omanote.ui.R
import com.iambishistha.omanote.domain.Todo

/** The reminder notification: "Reminder", the todo's title, and Done / Snooze / Dismiss (copy from ToastHost.tsx). */
object ReminderNotifications {
    const val CHANNEL_ID = "reminders"
    const val EXTRA_OPEN_TODO = "com.iambishistha.omanote.OPEN_TODO"

    fun notificationId(todoId: String) = todoId.hashCode()

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    fun post(context: Context, title: String, todo: Todo, occurrenceDateKey: String, snoozeMinutes: Int) {
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 0,
            // The app's own launcher activity (MainActivity), found by package: this file lives in :ui.
            (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent())
                .setData(Uri.parse("omanote://todo/${Uri.encode(todo.id)}"))
                .putExtra(EXTRA_OPEN_TODO, todo.id)
                // Single top: an app that is already open gets onNewIntent and opens the todo, rather than being rebuilt.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND_COLOR)
            .setContentTitle(title)
            .setContentText(todo.title)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Done", action(context, ReminderActionReceiver.ACTION_DONE, todo.id, occurrenceDateKey))
        // Snooze moves the due time, which would knock a series or a repeating reminder off its schedule.
        if (todo.recurrence == null && todo.reminderEveryMinutes == null) {
            builder.addAction(0, "Snooze ${snoozeMinutes}m", action(context, ReminderActionReceiver.ACTION_SNOOZE, todo.id, occurrenceDateKey))
        }
        builder.addAction(0, "Dismiss", action(context, ReminderActionReceiver.ACTION_DISMISS, todo.id, occurrenceDateKey))
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(notificationId(todo.id), builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS was refused; the canvas notice asks for it.
        }
    }

    fun cancel(context: Context, todoId: String) = NotificationManagerCompat.from(context).cancel(notificationId(todoId))

    private fun action(context: Context, action: String, todoId: String, occurrenceDateKey: String) = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, ReminderActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("omanote://reminder/${Uri.encode(todoId)}/$action"))
            .putExtra(ReminderReceiver.EXTRA_TODO_ID, todoId)
            .putExtra(ReminderReceiver.EXTRA_OCCURRENCE, occurrenceDateKey),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}


/** The brand green (app/src/main/res/values/colors.xml `brand`). */
private const val BRAND_COLOR = 0xFF578910.toInt()
