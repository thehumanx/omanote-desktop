package com.iambishistha.omanote.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.icons.Lucide
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * Whether this window shows sections in a sidebar when it's wide enough (the desktop; spec
 * 2026-12-02-desktop-sidebar-design). The phone never does: it keeps the pull-down row and the
 * avatar sheet.
 */
val LocalSideNav = staticCompositionLocalOf { false }

/**
 * The sidebar's width, for overlays drawn over the whole window (the composer, sheets): they
 * centre on the content beside it, not on the window.
 */
val LocalSideInset = staticCompositionLocalOf { 0.dp }

/** Which sidebar the shell is showing (NONE on the phone and in a narrow window). */
val LocalSideNavMode = androidx.compose.runtime.compositionLocalOf { SideNavMode.NONE }

/** How wide the column grows on desktop while a folder is open beside its section's list. */
val SPLIT_COLUMN = 1120.dp

/** How the sidebar shows at a window width: full, an icon rail, or not at all (the phone layout). */
enum class SideNavMode(val width: Dp) { FULL(240.dp), RAIL(64.dp), NONE(0.dp) }

fun sideNavMode(enabled: Boolean, windowWidth: Dp): SideNavMode = when {
    !enabled -> SideNavMode.NONE
    windowWidth >= 1100.dp -> SideNavMode.FULL
    windowWidth >= 760.dp -> SideNavMode.RAIL
    else -> SideNavMode.NONE
}

private data class SideItem(val label: String, val icon: ImageVector, val route: Route, val count: Int? = null)

/** Whether [current] is in [item]'s section (an open folder counts as its section). */
private fun SideItem.isCurrent(current: Route): Boolean = when (route) {
    is Route.Todos -> current is Route.Todos
    is Route.Notes -> current is Route.Notes
    is Route.Bookmarks -> current is Route.Bookmarks
    is Route.Explore -> current is Route.Explore
    is Route.Guide -> current is Route.Guide
    else -> current == route
}

/**
 * The desktop's sidebar: the profile (it opens the profile menu, as the avatar does on the phone),
 * every section with its count, then Tags and Insights, and Search, Trash and Settings at the foot.
 */
@Composable
fun SideNav(
    mode: SideNavMode,
    current: Route,
    counts: SectionCounts,
    profileName: String,
    onSelect: (Route) -> Unit,
    onProfile: () -> Unit,
    onSearch: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Search is open beside the sidebar: it's the one marked. */
    searching: Boolean = false,
) {
    val c = Omanote.colors
    val line = c.line
    val full = mode == SideNavMode.FULL
    val sections = listOf(
        SideItem("Today", Lucide.Home, Route.Canvas),
        SideItem("Todos", Lucide.CheckSquare, Route.Todos(), counts.openTodos),
        SideItem("Notes", Lucide.FileText, Route.Notes(), counts.notes),
        SideItem("Pages", Lucide.Newspaper, Route.Pages, counts.pages),
        SideItem("Bookmarks", Lucide.Bookmark, Route.Bookmarks(), counts.bookmarks),
        SideItem("Events", Lucide.CalendarDays, Route.Events, counts.eventsThisWeek),
    )
    val more = listOf(
        SideItem("Tags", Lucide.Hash, Route.Explore()),
        SideItem("Insights", Lucide.Sparkles, Route.Insights),
    )
    Column(
        modifier
            .width(mode.width)
            .fillMaxHeight()
            .background(c.surface)
            .drawBehind { drawLine(line, Offset(size.width, 0f), Offset(size.width, size.height), 1.dp.toPx()) }
            .statusBarsPadding()
            .padding(horizontal = if (full) 12.dp else 8.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // The profile: the phone's avatar, with the name beside it when there's room.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onProfile)
                .semantics { contentDescription = "Profile and more" }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (full) Arrangement.Start else Arrangement.Center,
        ) {
            com.iambishistha.omanote.ui.profile.UserAvatar(Modifier.size(32.dp))
            if (full) {
                Spacer(Modifier.width(10.dp))
                Text(profileName.ifBlank { "omanote" }, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(12.dp))
        for (item in sections) SideRow(item.label, item.icon, !searching && item.isCurrent(current), full, item.count) { onSelect(item.route) }
        Spacer(Modifier.height(14.dp))
        for (item in more) SideRow(item.label, item.icon, !searching && item.isCurrent(current), full, null) { onSelect(item.route) }
        Spacer(Modifier.weight(1f))
        // A desktop update, once there is one (nothing on the phone, which Play updates).
        com.iambishistha.omanote.ui.update.UpdateLine(full)
        if (onSearch != null) SideRow("Search", Lucide.Search, searching, full, null, onSearch)
        SideRow("Trash", Lucide.Trash2, !searching && current == Route.Trash, full, null) { onSelect(Route.Trash) }
        SideRow("Settings", Lucide.Settings, !searching && current == Route.Settings, full, null) { onSelect(Route.Settings) }
    }
}

@Composable
private fun SideRow(label: String, icon: ImageVector, selected: Boolean, full: Boolean, count: Int?, onClick: () -> Unit) {
    val c = Omanote.colors
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val fill = when {
        selected -> c.navActive
        hovered -> c.surfaceHover
        else -> Color.Transparent
    }
    val ink = if (selected) c.navActiveInk else c.ink
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(fill)
            .hoverable(hover).clickable(onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = if (full) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (full) Arrangement.Start else Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) c.navActiveInk else c.inkMuted, modifier = Modifier.size(18.dp))
        if (full) {
            Spacer(Modifier.width(12.dp))
            Text(label, color = ink, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
            if (count != null && count > 0) Text("$count", color = if (selected) c.navActiveInk.copy(alpha = 0.7f) else c.inkFaint, fontSize = 13.sp)
        }
    }
    // Rail: the name shows beside a hovered icon.
    if (!full && hovered) Box(Modifier.size(0.dp)) {
        androidx.compose.ui.window.Popup(offset = androidx.compose.ui.unit.IntOffset(56, -30)) {
            Text(label, color = c.inkInverted, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.ink).padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}
