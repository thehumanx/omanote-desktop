package com.iambishistha.omanote.data.calendar

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** This device's calendar settings, as Settings shows them. */
data class CalendarSettings(
    /** [accountKey]; null when not connected. */
    val account: String? = null,
    /** The address, for showing on this device only. */
    val address: String? = null,
    val connectedAt: Long = 0,
    val paused: Boolean = false,
    /** "Tick meetings when they're over". */
    val tickMeetings: Boolean = true,
    val lastSyncedAt: Long? = null,
    /** Only signing in again helps. */
    val needsSignIn: Boolean = false,
    internal val syncToken: String? = null,
    internal val omanoteCalendar: String? = null,
    /** Google's sync token for the omanote calendar, after the calendar's own id and a "|". */
    internal val omanoteToken: String? = null,
)

internal class CalendarStateStore(private val dao: CalendarDao) {
    val flow: Flow<CalendarSettings> = dao.observeState().map(::read)
    suspend fun get(): CalendarSettings = read(dao.state())
    suspend fun set(key: String, value: String?) { if (value == null) dao.clearState(key) else dao.setState(key, value) }

    private fun read(rows: List<CalendarStateEntity>): CalendarSettings {
        val m = rows.associate { it.key to it.value }
        return CalendarSettings(
            m[ACCOUNT], m[ADDRESS], m[CONNECTED]?.toLongOrNull() ?: 0, m[PAUSED] == "1", m[TICK] != "0", m[LAST]?.toLongOrNull(), m[SIGN_IN] == "1", m[TOKEN], m[CALENDAR], m[OMANOTE_TOKEN],
        )
    }

    companion object {
        const val ACCOUNT = "account"; const val ADDRESS = "address"; const val CONNECTED = "connectedAt"; const val PAUSED = "paused"
        const val TICK = "tick"; const val LAST = "lastSynced"; const val SIGN_IN = "needsSignIn"; const val TOKEN = "syncToken"; const val CALENDAR = "omanoteCalendar"; const val OMANOTE_TOKEN = "omanoteToken"
    }
}
