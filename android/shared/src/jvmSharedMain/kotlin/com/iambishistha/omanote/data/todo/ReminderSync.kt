package com.iambishistha.omanote.data.todo

/**
 * Tells the reminder layer that these todos changed, so it can book, move or cancel their
 * alarms. Called after each action's transaction commits. The data layer doesn't know how
 * reminders fire; `system/reminders/AlarmScheduler` does.
 */
interface ReminderSync {
    suspend fun sync(todoIds: Collection<String>)
}

object NoReminderSync : ReminderSync {
    override suspend fun sync(todoIds: Collection<String>) = Unit
}
