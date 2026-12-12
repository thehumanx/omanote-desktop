package com.iambishistha.omanote.ui.shell

import com.iambishistha.omanote.ui.tour.tourAnchor
import com.iambishistha.omanote.ui.hints.hintAnchor

import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek

/** What the avatar sheet shows beside each section. */
data class SectionCounts(val openTodos: Int, val notes: Int, val bookmarks: Int, val eventsThisWeek: Int, val pages: Int = 0)

/** Live counts for the avatar sheet: open todos, notes, bookmarks, and this week's events (Mon–Sun). */
class SectionCountsModel(repos: Repositories, clock: Clock, todayKey: StateFlow<String>, scope: CoroutineScope) {
    val counts: StateFlow<SectionCounts> = combine(
        repos.todos.observeLive(), repos.notes.observeLive(), repos.bookmarks.observeLive(), repos.events.observeLive(),
        combine(repos.pages.observeLive(), todayKey) { pages, today -> pages.count { it.deletedAt == null } to today },
    ) { todos, notes, bookmarks, events, (pages, today) ->
        val monday = fromDateKey(today).with(DayOfWeek.MONDAY)
        val from = toDateKey(monday)
        val to = toDateKey(monday.plusDays(6))
        SectionCounts(
            openTodos = countOpenTodos(todos),
            notes = notes.count { it.deletedAt == null },
            bookmarks = countBookmarks(bookmarks),
            eventsThisWeek = events.count { it.deletedAt == null && it.createdDateKey in from..to },
            pages = pages,
        )
    }.stateIn(scope, SharingStarted.Eagerly, SectionCounts(0, 0, 0, 0))
}

/** Open todos as the Todos page lists them: not checklist items inside pages, not repeating-series masters. */
fun countOpenTodos(todos: List<com.iambishistha.omanote.domain.Todo>): Int =
    todos.count { it.status == "open" && it.deletedAt == null && it.pageId == null && it.recurrence == null }

/** The links the Bookmarks screen lists: a page's own links stay in the page. */
fun countBookmarks(bookmarks: List<com.iambishistha.omanote.domain.Bookmark>): Int = bookmarks.count { it.deletedAt == null && it.pageId == null }


/** How a screen's avatar opens the sheet AppShell owns. */
class AvatarControls(val open: () -> Unit, /** The sidebar already shows the profile (desktop): no avatar in the heading. */ val inSideNav: Boolean = false)

val LocalAvatarControls = compositionLocalOf { AvatarControls(open = {}) }

/** The avatar on the canvas heading: opens the avatar sheet; carries the first-run hint. */
@Composable
fun AvatarButton() {
    val c = Omanote.colors
    val controls = LocalAvatarControls.current
    if (controls.inSideNav) return
    Box {
        // A 40dp avatar inside a 48dp touch target.
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .tourAnchor(com.iambishistha.omanote.ui.tour.TourTarget.SECTIONS)
                .hintAnchor(com.iambishistha.omanote.ui.hints.HintId.EXPLORE_TAG)
                .clickable { controls.open() }
                .semantics { contentDescription = "Your sections and settings"; role = Role.Button },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) { com.iambishistha.omanote.ui.profile.UserAvatar(Modifier.size(40.dp)) }
        // Direct sync's mark on the avatar's corner: the dot sits on the 40dp photo's edge, 3dp inside the 48dp target.
        val sync = com.iambishistha.omanote.ui.sync.LocalSyncMark.current
        Box(Modifier.align(androidx.compose.ui.Alignment.BottomEnd)) { com.iambishistha.omanote.ui.sync.SyncMark(sync.status, sync.hasPeers, sync.connected, dotOffset = (-3).dp) }
    }
}
