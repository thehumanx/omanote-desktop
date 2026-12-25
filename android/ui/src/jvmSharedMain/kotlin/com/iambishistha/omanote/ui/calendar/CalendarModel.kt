package com.iambishistha.omanote.ui.calendar

import com.iambishistha.omanote.data.calendar.CalendarSettings
import com.iambishistha.omanote.data.calendar.CalendarStatus
import com.iambishistha.omanote.data.calendar.CalendarSync
import com.iambishistha.omanote.data.calendar.CalendarTrouble
import com.iambishistha.omanote.system.calendar.CalendarSignIn
import com.iambishistha.omanote.system.calendar.SignInResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val NOT_ALLOWED_MESSAGE = "Google signed you in, but omanote wasn't allowed to use your calendar. Try again and leave the calendar box ticked."
const val CONNECT_FAILED_MESSAGE = "omanote couldn't connect to Google. Check your internet connection and try again."

/**
 * Settings → Google Calendar. It lives as long as the app does, so signing in carries on while you're in
 * the browser or on another screen.
 */
class CalendarModel(private val signIn: CalendarSignIn, private val calendar: CalendarSync, private val scope: CoroutineScope) {
    /** Null until read. */
    val settings: StateFlow<CalendarSettings?> = calendar.settings.stateIn(scope, SharingStarted.Eagerly, null)
    val status: StateFlow<CalendarStatus> = calendar.status

    /** Waiting for the person to finish at Google. */
    val connecting = MutableStateFlow(false)
    /** Why the last try didn't work. */
    val problem = MutableStateFlow<String?>(null)
    private var trying: Job? = null

    fun connect() {
        if (trying?.isActive == true) return
        problem.value = null
        connecting.value = true
        trying = scope.launch {
            try {
                when (signIn.signIn()) {
                    SignInResult.DONE -> try {
                        calendar.connect()
                    } catch (e: CalendarTrouble) {
                        problem.value = CONNECT_FAILED_MESSAGE
                    }
                    SignInResult.NOT_ALLOWED -> problem.value = NOT_ALLOWED_MESSAGE
                    SignInResult.FAILED -> problem.value = CONNECT_FAILED_MESSAGE
                    SignInResult.CANCELLED -> Unit
                }
            } finally { connecting.value = false }
        }
    }

    fun cancel() { trying?.cancel() }
    fun syncNow() = calendar.syncSoon()
    fun disconnect() { problem.value = null; scope.launch { calendar.disconnect() } }
    fun setKeepInSync(on: Boolean) { scope.launch { calendar.setPaused(!on) } }
    fun setTickMeetings(on: Boolean) { scope.launch { calendar.setTickMeetings(on) } }
}
