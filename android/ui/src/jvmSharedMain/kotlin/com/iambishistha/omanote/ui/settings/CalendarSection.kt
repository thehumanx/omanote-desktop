package com.iambishistha.omanote.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.calendar.CalendarSettings
import com.iambishistha.omanote.data.calendar.CalendarStatus
import com.iambishistha.omanote.platform.forDevice
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.sync.formatLastSynced
import com.iambishistha.omanote.ui.theme.Omanote

/** What Settings → Google Calendar shows. */
data class CalendarSectionState(
    val settings: CalendarSettings,
    val status: CalendarStatus,
    val connecting: Boolean,
    val problem: String?,
    val now: Long,
)

/** What its rows do. */
class CalendarSectionActions(
    val connect: () -> Unit = {},
    val cancel: () -> Unit = {},
    val syncNow: () -> Unit = {},
    val keepInSync: (Boolean) -> Unit = {},
    val tickMeetings: (Boolean) -> Unit = {},
    val disconnect: () -> Unit = {},
)

/** "sam@example.com" as "sa•••••@example.com": Settings gets shown around. */
fun maskAddress(address: String): String {
    val name = address.substringBefore('@')
    return name.take(if (name.length > 2) 2 else 1) + "•••••" + address.drop(name.length)
}

/** How the calendar is doing, in a few words. */
fun calendarLine(state: CalendarSectionState): String = when {
    state.settings.paused -> "Paused"
    state.status == CalendarStatus.Syncing -> "Syncing…"
    state.status == CalendarStatus.Waiting -> "Can't reach Google right now. omanote will try again by itself."
    else -> state.settings.lastSyncedAt?.let { formatLastSynced(it, state.now) } ?: "Not synced yet"
}

/** Settings → Google Calendar (spec 2026-12-24-calendar-sync-design; its look: the lab beside the spec). */
@Composable
fun ColumnScope.CalendarSection(state: CalendarSectionState, actions: CalendarSectionActions) {
    val c = Omanote.colors
    val s = state.settings
    val connected = s.account != null
    val problem: @Composable () -> Unit = { state.problem?.let { Text(it, color = c.dangerInk, fontSize = 13.sp, lineHeight = 18.sp) } }
    when {
        state.connecting -> Item(
            forDevice("Choose your Google account", "Finish in your browser"),
            forDevice("Allow omanote to use your calendar when Google asks.", "Choose your Google account there and allow omanote to use your calendar. This page updates by itself."),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OButton("Waiting for Google…", {}, variant = ButtonVariant.Soft, enabled = false)
                OButton("Cancel", actions.cancel, variant = ButtonVariant.Ghost)
            }
        }
        !connected -> Item(
            "See your Google events as todos on their day",
            "Your Google events show up here as todos, and your todos and events show up in Google, in a calendar named omanote. A todo's notes are never sent. omanote talks to Google straight from this device.",
        ) {
            problem()
            OButton("Connect", actions.connect)
            Text("Todos you already have aren't sent until you edit them.", color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
        }
        s.needsSignIn -> Item("Sign in again", "What you change here is kept and sent afterwards.", warning = "Google needs you to sign in again.") {
            problem()
            OButton("Sign in", actions.connect)
        }
        else -> Item("Connected", listOfNotNull(s.address?.let(::maskAddress), calendarLine(state)).joinToString(" · ")) {
            OButton("Sync now", actions.syncNow, variant = ButtonVariant.Soft, enabled = !s.paused && state.status != CalendarStatus.Syncing)
        }
    }
    if (!connected) return
    if (!s.needsSignIn && !state.connecting) SwitchItem("Keep in sync", "While omanote is open. When off, nothing is sent or fetched.", !s.paused, actions.keepInSync)
    SwitchItem("Tick meetings when they're over", "Only for events that came from Google. Your own todos wait for you to tick them.", s.tickMeetings, actions.tickMeetings)
    Item("Disconnect", "On this device. Your todos stay in omanote and your events stay in Google.") {
        OButton("Disconnect", actions.disconnect, variant = ButtonVariant.Soft)
    }
}
