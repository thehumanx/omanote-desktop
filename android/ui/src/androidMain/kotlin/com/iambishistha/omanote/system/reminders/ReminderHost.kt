package com.iambishistha.omanote.system.reminders

import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.ReminderPrefs

/** What the reminder receivers need from the application, which implements this. */
interface ReminderHost {
    val alarmScheduler: AlarmScheduler
    val todoActions: TodoActions
    val reminderPrefs: ReminderPrefs
}

internal val android.content.Context.reminderHost: ReminderHost get() = applicationContext as ReminderHost
