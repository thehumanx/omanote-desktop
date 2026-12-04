package com.iambishistha.omanote.ui.todo

import androidx.compose.runtime.Composable

/** Asks for permission to post reminders the first time a todo gets one (Android 13+); nothing on desktop. */
@Composable
expect fun rememberNotificationPermissionRequest(): (hasReminder: Boolean) -> Unit
