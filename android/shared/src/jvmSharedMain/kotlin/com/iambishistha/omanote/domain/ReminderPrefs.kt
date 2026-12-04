package com.iambishistha.omanote.domain

/**
 * How reminders behave, with the web's defaults (src/lib/user-settings.ts): fire at the due
 * time (no lead) and snooze for 10 minutes. Plan 8 stores these in Settings.
 */
data class ReminderPrefs(val leadMinutes: Int = 0, val snoozeMinutes: Int = 10)
