package com.iambishistha.omanote.ui.shell

import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import com.iambishistha.omanote.ui.theme.frosted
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.icons.Phosphor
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

/** The right panel's width while one is open beside the screen: the composer centres on the screen's column, clear of it. */
val LocalEndInset = staticCompositionLocalOf { 0.dp }

/** Which sidebar the shell is showing (NONE on the phone and in a narrow window). */
val LocalSideNavMode = androidx.compose.runtime.compositionLocalOf { SideNavMode.NONE }

/** How wide the column grows on desktop while a folder is open beside its section's list. */
val SPLIT_COLUMN = 1120.dp

/** A page beside the screen (spec 2026-12-11-page-beside-design; picked in its lab): the screen's width, the gap, and the open and close time. */
val PAGE_SPLIT_LEFT = 420.dp
val PAGE_SPLIT_GAP = 16.dp
const val PAGE_SPLIT_MS = 320

/** The sidebar's sections as "list" (rows) or "tiles" (a grid); the setting Appearance → Sidebar. */
val LocalSidebarStyle = androidx.compose.runtime.compositionLocalOf { "list" }

/**
 * This window's tabs (spec 2026-12-11-zen-shell-design): the pages open in it, in the order they
 * were opened, and the bookmarks pinned to its sidebar. [onChange] keeps them for the next launch;
 * they're how this computer's window is arranged, so they don't sync.
 */
class SideTabs(openPages: List<String>, pinnedLinks: List<String>, private val onChange: (pages: List<String>, links: List<String>) -> Unit) {
    val pages = androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(openPages.distinct()) }
    val links = androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(pinnedLinks.distinct()) }
    private fun save() = onChange(pages.toList(), links.toList())
    fun openPage(id: String) { if (id !in pages) { pages.add(id); save() } }
    fun closePage(id: String) { if (pages.remove(id)) save() }
    fun pin(id: String) { if (id !in links) { links.add(id); save() } }
    fun unpin(id: String) { if (links.remove(id)) save() }
    fun isPinned(id: String) = id in links
    /** Pins a page open beside omanote by its address, without saving it as a bookmark. */
    fun pinAddress(url: String, title: String?) { if (pinnedAddress(url) == null) { links.add(addressPin(url, title)); save() } }
    /** The pin holding [url] by address, if there is one. */
    fun pinnedAddress(url: String): String? = links.firstOrNull { pin -> pinAddress(pin)?.first?.let { sameAddressPin(it, url) } == true }
    /** The link open beside omanote (the desktop's page), so a pinned bookmark at it shows open. */
    var openLink by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** The open link's page title, once it has loaded. */
    var openLinkTitle by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** Closes the link open beside omanote (the desktop's page panel). */
    var closeLink: () -> Unit = {}
    /** Drops the tabs whose page or bookmark is gone (deleted here or on another device). */
    fun keepOnly(pageIds: Set<String>?, linkIds: Set<String>?) {
        val p = pageIds?.let { ids -> pages.removeAll { it !in ids } } ?: false
        // A pin by address has no bookmark to lose.
        val l = linkIds?.let { ids -> links.removeAll { it !in ids && pinAddress(it) == null } } ?: false
        if (p || l) save()
    }
}

/**
 * A pin by address ("u:" then the address and its title, each URL-encoded so the list's commas and
 * the "|" between them can't clash); any other pin is a bookmark's id.
 */
fun addressPin(url: String, title: String?): String =
    "u:" + java.net.URLEncoder.encode(url, "UTF-8") + "|" + java.net.URLEncoder.encode(title.orEmpty(), "UTF-8")

/** The address and title in a pin made by [addressPin]; null for a bookmark's pin. */
fun pinAddress(pin: String): Pair<String, String?>? {
    if (!pin.startsWith("u:")) return null
    val (url, title) = pin.removePrefix("u:").split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    return java.net.URLDecoder.decode(url, "UTF-8") to java.net.URLDecoder.decode(title, "UTF-8").ifBlank { null }
}

private fun sameAddressPin(a: String, b: String): Boolean {
    fun norm(u: String) = u.trim().substringAfter("://").removePrefix("www.").trimEnd('/')
    return norm(a).equals(norm(b), ignoreCase = true)
}

/** The window's [SideTabs]; none on the phone. */
val LocalSideTabs = staticCompositionLocalOf<SideTabs?> { null }

/** A tab as the sidebar shows it: an open page, or a pinned link with its site's icon. */
data class SideTab(val id: String, val label: String, val faviconUrl: String? = null)

/** What the sidebar's tabs show and do. */
class SideTabsContent(
    val pages: List<SideTab>,
    val shownPage: String?,
    val onOpenPage: (String) -> Unit,
    val onClosePage: (String) -> Unit,
    val onNewPage: () -> Unit,
    /** Pages pinned with the page's Pin, first under Pinned. Unpinning one unpins the page everywhere. */
    val pinnedPages: List<SideTab> = emptyList(),
    val onUnpinPage: (String) -> Unit = {},
    val links: List<SideTab>,
    /** The pinned link open beside omanote, if one is. */
    val shownLink: String? = null,
    val onOpenLink: (String) -> Unit,
    val onUnpin: (String) -> Unit,
    /** The link open beside omanote when it isn't pinned: a row of its own under Open. */
    val openLink: SideTab? = null,
    val onCloseLink: () -> Unit = {},
)

/** The narrowest window that shows the sidebar; under it, the phone layout. */
val SIDEBAR_MIN_WIDTH = 760.dp

/** The fold disc's top, and how near the cursor must come for it to show. */
val FOLD_DISC_TOP = 28.dp
val FOLD_DISC_REACH = 72.dp

/** The cards on the frame: their inset from the window's edges, the gap between two, and their corner. */
val FRAME_INSET = 8.dp

/** How far down the screen's card starts in the room an open folder's layer fills (it's trimmed to the card). */
val LocalCardTop = androidx.compose.runtime.compositionLocalOf { 0.dp }
val CARD_RADIUS = 10.dp

/** The sidebar folding or unfolding by hand: the page split's pace. */
const val SIDE_FOLD_MS = 320

/** The narrowest a page beside the screen may be; with less room it opens over everything. */
val PAGE_BESIDE_MIN = 400.dp

/** Dragged, the screen beside an open page keeps at least this much. */
val PAGE_SPLIT_LEFT_MIN = 340.dp

/**
 * How wide the screen is beside an open page on the desktop's frame, as last dragged by the line
 * between the two cards ([PAGE_SPLIT_LEFT] until then). [onChange] keeps it for the next launch.
 */
class PageSplit(left: Dp = PAGE_SPLIT_LEFT, private val onChange: (Dp) -> Unit = {}) {
    var left by androidx.compose.runtime.mutableStateOf(left)
        private set
    /** Mid-drag: the screen's new width (the shell keeps it within both cards' minimums). */
    fun drag(left: Dp) { this.left = left }
    fun settle() = onChange(left)
    /** A double-click on the line: back to the default split. */
    fun reset() { left = PAGE_SPLIT_LEFT; onChange(left) }
}

/**
 * Whether the window has room for the right panel (a page, folder or tag beside the screen). Without
 * it, a folder lifts over the screen and a tag opens in Tags (spec 2026-12-22-folder-panel-design).
 */
val LocalPanelFits = androidx.compose.runtime.compositionLocalOf { false }

/** The window's [PageSplit]; none on the phone, where a page beside keeps [PAGE_SPLIT_LEFT]. */
val LocalPageSplit = staticCompositionLocalOf<PageSplit?> { null }

/** The screen's width beside an open page in a pane [room] wide (past the sidebar): [wanted], kept so both cards keep their minimums. */
fun pageSplitLeft(room: Dp, wanted: Dp): Dp =
    if (room - PAGE_BESIDE_MIN < PAGE_SPLIT_LEFT_MIN) PAGE_SPLIT_LEFT_MIN.coerceAtMost(room) else wanted.coerceIn(PAGE_SPLIT_LEFT_MIN, room - PAGE_BESIDE_MIN)

/**
 * Whether a page can sit beside the screen in a pane [width] wide: the sidebar shows ([mode]) and
 * both get their minimums. The sidebar never folds to make that room: without it, the page opens over.
 */
fun pageFitsBeside(width: Dp, mode: SideNavMode): Boolean =
    mode != SideNavMode.NONE && width - mode.width >= PAGE_SPLIT_LEFT_MIN + PAGE_BESIDE_MIN

/** How the sidebar shows at a window width: full, an icon rail, or not at all (the phone layout). */
enum class SideNavMode(val width: Dp) { FULL(240.dp), RAIL(64.dp), NONE(0.dp) }

/** The sidebar folded to its icons by hand ([collapsed]); [onChange] keeps the choice for the next launch. */
class SideNavCollapse(collapsed: Boolean, private val onChange: (Boolean) -> Unit) {
    var collapsed by androidx.compose.runtime.mutableStateOf(collapsed)
        private set
    fun toggle() { collapsed = !collapsed; onChange(collapsed) }
}

/** The window's [SideNavCollapse]; none (never folded) on the phone and in tests that don't ask. */
val LocalSideNavCollapse = staticCompositionLocalOf<SideNavCollapse?> { null }

/**
 * The sidebar keeps its labels, so it's the person who folds it ([collapsed]). It gives way by itself
 * only for a folder open [beside] its section's list, when neither would have the room to be read.
 */
fun sideNavMode(enabled: Boolean, windowWidth: Dp, collapsed: Boolean = false, beside: Boolean = false): SideNavMode = when {
    !enabled || windowWidth < SIDEBAR_MIN_WIDTH -> SideNavMode.NONE
    collapsed -> SideNavMode.RAIL
    beside && windowWidth < SideNavMode.FULL.width + PAGE_SPLIT_LEFT_MIN + PAGE_BESIDE_MIN -> SideNavMode.RAIL
    else -> SideNavMode.FULL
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
    /**
     * How far unfolded, 0 (icons) to 1 (labels), while it slides: the full layout is clipped to the
     * sliding [width] and its labels fade, out early on folding and in late on unfolding.
     */
    reveal: Float = if (mode == SideNavMode.FULL) 1f else 0f,
    width: Dp = mode.width,
    /** Open pages and pinned links; none in tests and on the phone. */
    tabs: SideTabsContent? = null,
    /** A past day open on the canvas: the Today row shows it, with a pill back to today. */
    canvasDay: String? = null,
    onCanvasToday: () -> Unit = {},
) {
    val tiles = LocalSidebarStyle.current == "tiles"
    val c = Omanote.colors
    // Frosted glass over a scene (the lab's option B); the plain surface otherwise.
    val nav = com.iambishistha.omanote.ui.theme.rememberNavColors()
    val full = reveal > 0f
    val labels = ((reveal - 0.4f) / 0.6f).coerceIn(0f, 1f)
    val sections = listOf(
        SideItem(canvasDay ?: "Today", Phosphor.House, Route.Canvas),
        SideItem("Todos", Phosphor.CheckSquare, Route.Todos(), counts.openTodos),
        SideItem("Notes", Phosphor.FileText, Route.Notes()),
        SideItem("Bookmarks", Phosphor.BookmarkSimple, Route.Bookmarks()),
        SideItem("Events", Phosphor.CalendarDots, Route.Events, counts.eventsThisWeek),
        SideItem("Pages", Phosphor.Newspaper, Route.Pages),
        SideItem("Files", Phosphor.Copy, Route.Files),
    )
    val more = listOf(
        SideItem("Tags", Phosphor.Hash, Route.Explore()),
        SideItem("Insights", Phosphor.Sparkle, Route.Insights),
    )
    Column(
        modifier
            .width(width)
            .fillMaxHeight()
            .clipToBounds()
            // It sits straight on the window's frame (or the scene): no panel, frost or line of its own.
            .statusBarsPadding()
            .padding(horizontal = if (full) 12.dp else 8.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      // While it slides, the full layout keeps its own width and the sidebar's edge clips it.
      Column(if (full) Modifier.fillMaxHeight().wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(SideNavMode.FULL.width - 24.dp) else Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      androidx.compose.runtime.CompositionLocalProvider(LocalSideLabels provides labels) {
        // The profile: the phone's avatar, with the name beside it when there's room.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onProfile)
                .semantics { contentDescription = "Profile and more" }
                // The avatar keeps its place folded and unfolded, over the icons below it.
                .padding(start = if (full) 4.dp else 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (full) Arrangement.Start else Arrangement.Center,
        ) {
            // The phone's sync mark, on the avatar's corner: the dot on the 32dp photo's edge.
            val sync = com.iambishistha.omanote.ui.sync.LocalSyncMark.current
            // Resting the pointer on the photo says what the dot means (the dot is too small to aim at).
            val avatarHover = remember { MutableInteractionSource() }
            val onAvatar by avatarHover.collectIsHoveredAsState()
            Box(Modifier.size(32.dp).hoverable(avatarHover)) {
                if (sync.hasPeers) com.iambishistha.omanote.ui.components.HoverTip(com.iambishistha.omanote.ui.sync.syncMarkTip(sync.status, sync.connected), onAvatar, wide = true)
                com.iambishistha.omanote.ui.profile.UserAvatar(Modifier.size(32.dp))
                Box(Modifier.align(Alignment.BottomEnd)) {
                    com.iambishistha.omanote.ui.sync.SyncMark(sync.status, sync.hasPeers, sync.connected, ring = if (nav.glass) nav.active else c.surface, dotSize = 9.dp, dotOffset = 2.dp, badgeSize = 16.dp, badgeOffset = 4.dp)
                }
            }
            if (full) {
                Spacer(Modifier.width(10.dp))
                Text(profileName.ifBlank { "omanote" }, modifier = Modifier.graphicsLayer { alpha = labels }, color = nav.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(12.dp))
        // The middle scrolls when there are more tabs than room; the foot stays put.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (tiles && full) SectionTiles(sections.map { Triple(it, !searching && it.isCurrent(current), it.count) }, onSelect)
        else for (item in sections) SideRow(item.label, item.icon, !searching && item.isCurrent(current), full, item.count, files = item.route == Route.Files, back = if (item.route == Route.Canvas && canvasDay != null) onCanvasToday else null) { onSelect(item.route) }
        Spacer(Modifier.height(14.dp))
        for (item in more) SideRow(item.label, item.icon, !searching && item.isCurrent(current), full, null) { onSelect(item.route) }
        tabs?.let { t ->
            if (t.pinnedPages.isNotEmpty() || t.links.isNotEmpty()) {
                TabsHeading("Pinned", full)
                for (page in t.pinnedPages) SideRow(page.label, Phosphor.FileText, false, full, null, closeLabel = "Unpin ${page.label}", onClose = { t.onUnpinPage(page.id) }, open = page.id == t.shownPage) { t.onOpenPage(page.id) }
                for (link in t.links) SideRow(link.label, Phosphor.Globe, false, full, null, image = link.faviconUrl, closeLabel = "Unpin ${link.label}", onClose = { t.onUnpin(link.id) }, open = link.id == t.shownLink) { t.onOpenLink(link.id) }
            }
            TabsHeading("Open", full)
            t.openLink?.let { link -> SideRow(link.label, Phosphor.Globe, false, full, null, image = link.faviconUrl, closeLabel = "Close ${link.label}", onClose = t.onCloseLink, open = true) {} }
            // An open page or link is open beside the screen you're on, not where you are: it has its
            // own mark (an outline), and the screen keeps the filled chip.
            for (page in t.pages) SideRow(page.label, Phosphor.FileText, false, full, null, closeLabel = "Close ${page.label}", onClose = { t.onClosePage(page.id) }, open = page.id == t.shownPage) { t.onOpenPage(page.id) }
            SideRow("New page", Phosphor.Plus, false, full, null, faint = true) { t.onNewPage() }
        }
        }
        // A desktop update, once there is one (nothing on the phone, which Play updates).
        com.iambishistha.omanote.ui.update.UpdateLine(full)
        if (onSearch != null) SideRow("Search", Phosphor.MagnifyingGlass, searching, full, null, onClick = onSearch)
        SideRow("Trash", Phosphor.Trash, !searching && current == Route.Trash, full, null) { onSelect(Route.Trash) }
        SideRow("Settings", Phosphor.GearSix, !searching && current == Route.Settings, full, null) { onSelect(Route.Settings) }
      }
      }
    }
}

/** The sidebar's labels' opacity while it slides (1 at rest). */
private val LocalSideLabels = staticCompositionLocalOf { 1f }

/**
 * The fold: a small disc on the sidebar's edge, level with the profile, its caret pointing the way
 * the sidebar will go. It shows while the cursor is near ([visible]). It sits half on the scene, so
 * its edge and caret hold their contrast on every background (FoldHandleContrastTest).
 */
@Composable
fun FoldHandle(edge: Dp, folded: Boolean, visible: Boolean, onToggle: () -> Unit) {
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    // It comes and goes with the cursor nearing it, easing like a hover.
    val shown by androidx.compose.animation.core.animateFloatAsState(if (visible) 1f else 0f, androidx.compose.animation.core.tween(com.iambishistha.omanote.ui.theme.Motion.BASE, easing = com.iambishistha.omanote.ui.theme.Motion.EaseOut), label = "fold-disc")
    if (shown <= 0f) return
    Box(
        Modifier.offset(x = edge - 12.dp, y = FOLD_DISC_TOP).statusBarsPadding().size(24.dp)
            .graphicsLayer { alpha = shown; scaleX = 0.85f + 0.15f * shown; scaleY = 0.85f + 0.15f * shown }
            .shadow(2.dp, androidx.compose.foundation.shape.CircleShape)
            .clip(androidx.compose.foundation.shape.CircleShape).background(base.surface)
            .border(1.dp, base.inkFaint, androidx.compose.foundation.shape.CircleShape)
            .clickable(onClick = onToggle)
            .semantics { contentDescription = if (folded) "Expand sidebar" else "Collapse sidebar"; role = androidx.compose.ui.semantics.Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(if (folded) Phosphor.CaretRight else Phosphor.CaretLeft, contentDescription = null, tint = base.ink, modifier = Modifier.size(12.dp)) }
}

/** A small heading over a group of tabs; a gap alone in the rail. */
@Composable
private fun TabsHeading(text: String, full: Boolean) {
    val nav = com.iambishistha.omanote.ui.theme.rememberNavColors()
    val labels = LocalSideLabels.current
    Spacer(Modifier.height(14.dp))
    if (full) Text(text, color = nav.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        maxLines = 1, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp).graphicsLayer { alpha = labels })
}

/**
 * The sections as tiles, three across (Zen's Essentials): each its icon, its count as a small badge,
 * the selected one raised as the selected tab is.
 */
@Composable
private fun SectionTiles(items: List<Triple<SideItem, Boolean, Int?>>, onSelect: (Route) -> Unit) {
    val nav = com.iambishistha.omanote.ui.theme.rememberNavColors()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in items.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((item, selected, count) in row) {
                val hover = remember { MutableInteractionSource() }
                val hovered by hover.collectIsHoveredAsState()
                val shape = RoundedCornerShape(12.dp)
                Box(
                    Modifier.weight(1f).height(48.dp)
                        .then(if (selected && nav.activeShadow.alpha > 0f) Modifier.shadow(3.dp, shape, ambientColor = nav.activeShadow, spotColor = nav.activeShadow) else Modifier)
                        .clip(shape).navFill(selected, hovered, rest = nav.hover.copy(alpha = nav.hover.alpha * 0.7f))
                        .then(if (selected && nav.activeEdge.alpha > 0f) Modifier.border(1.dp, nav.activeEdge, shape) else Modifier)
                        .hoverable(hover).clickable { onSelect(item.route) }
                        .semantics { contentDescription = item.label },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (selected) Phosphor.fill(item.icon) else item.icon, contentDescription = null, tint = if (selected) nav.activeInk else nav.inkMuted, modifier = Modifier.size(18.dp))
                    // The count as a badge in the tile's corner, on the same faint wash as a row's count
                    // pill: a bare number beside the icon read as an exponent.
                    if (count != null && count > 0) {
                        val countInk = if (selected) nav.activeInk else nav.inkMuted
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 5.dp)
                                .clip(CircleShape).background(countInk.copy(alpha = 0.1f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) { Text("$count", color = countInk, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1) }
                    }
                    if (item.route == Route.Files) com.iambishistha.omanote.ui.files.MovingPill(if (selected) nav.activeInk else nav.ink, small = true, Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 5.dp))
                    // The name, under the tile, while hovered.
                    if (hovered) {
                        val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.roundToPx() }
                        androidx.compose.ui.window.Popup(popupPositionProvider = remember(gap) { BelowTile(gap) }) {
                            val c = Omanote.colors
                            Text(item.label, color = c.inkInverted, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.ink).padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A tile's name, centred under it. */
private class BelowTile(private val gap: Int) : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize) =
        androidx.compose.ui.unit.IntOffset(anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2, anchorBounds.bottom + gap)
}

/**
 * A row of the sidebar: its icon (or [image], a site's icon, falling back to it), the label and
 * count when unfolded. [onClose] adds a ✕ at the end, read as [closeLabel], shown while hovered or
 * selected. [faint]: a quieter row (New page). [open]: a page or link open beside the screen,
 * outlined rather than filled.
 */
@Composable
private fun SideRow(label: String, icon: ImageVector, selected: Boolean, full: Boolean, count: Int?, image: String? = null, closeLabel: String? = null, onClose: (() -> Unit)? = null, faint: Boolean = false, open: Boolean = false, files: Boolean = false, back: (() -> Unit)? = null, onClick: () -> Unit) {
    val labels = LocalSideLabels.current
    val c = Omanote.colors
    val nav = com.iambishistha.omanote.ui.theme.rememberNavColors()
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    // Hover eases out like the rest of omanote's hovers rather than snapping.
    val ink = if (selected) nav.activeInk else nav.ink
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().height(40.dp)
            // The glass chip: a faint drop in the scene's hue and a hairline edge.
            .then(if (selected && nav.activeShadow.alpha > 0f) Modifier.shadow(3.dp, shape, ambientColor = nav.activeShadow, spotColor = nav.activeShadow) else Modifier)
            .clip(shape).navFill(selected, hovered, rest = nav.hover.copy(alpha = 0f))
            .then(if (selected && nav.activeEdge.alpha > 0f) Modifier.border(1.dp, nav.activeEdge, shape) else Modifier)
            .then(if (open && !selected) Modifier.border(1.dp, nav.inkMuted.copy(alpha = 0.35f), shape) else Modifier)
            .hoverable(hover).clickable(onClick = onClick)
            .semantics { contentDescription = label; if (open) stateDescription = "Open" }
            .padding(horizontal = if (full) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (full) Arrangement.Start else Arrangement.Center,
    ) {
        var imageFailed by remember(image) { mutableStateOf(false) }
        var imageShown by remember(image) { mutableStateOf(false) }
        // A site's icon over the row's own icon, which shows until it has arrived (one still loading,
        // or one that never comes, leaves no blank).
        if (image != null && !imageFailed) Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (!imageShown) Icon(icon, contentDescription = null, tint = if (faint) nav.inkMuted.copy(alpha = 0.7f) else nav.inkMuted, modifier = Modifier.size(18.dp))
            com.iambishistha.omanote.platform.RemoteImage(model = image, contentDescription = null, modifier = Modifier.size(18.dp).clip(RoundedCornerShape(4.dp)), onError = { imageFailed = true }, onLoaded = { imageShown = true })
        }
        else Icon(if (selected || open) com.iambishistha.omanote.ui.icons.Phosphor.fill(icon) else icon, contentDescription = null, tint = if (selected) nav.activeInk else if (open) nav.ink else if (faint) nav.inkMuted.copy(alpha = 0.7f) else nav.inkMuted, modifier = Modifier.size(18.dp))
        if (files && !full) Box(Modifier.size(0.dp).wrapContentSize(unbounded = true)) { com.iambishistha.omanote.ui.files.MovingBar(nav.ink, Modifier.offset(x = (-9).dp, y = 14.dp)) }
        if (full) {
            Spacer(Modifier.width(12.dp))
            Text(label, color = if (faint) nav.inkMuted else ink, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else if (open) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.weight(1f).graphicsLayer { alpha = labels })
            // A past day's row: the way back to today, always shown (a hover-only way back would hide it).
            if (back != null) Text(
                "Today",
                Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(nav.hover).clickable(onClickLabel = "Go to today", onClick = back).padding(horizontal = 8.dp, vertical = 2.dp),
                color = nav.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            )
            if (onClose != null && (hovered || selected || open)) Box(
                Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClose)
                    .semantics { contentDescription = closeLabel ?: "Close"; role = androidx.compose.ui.semantics.Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(Phosphor.X, contentDescription = null, tint = if (selected) nav.activeInk.copy(alpha = 0.7f) else nav.inkMuted, modifier = Modifier.size(12.dp)) }
            if (files) com.iambishistha.omanote.ui.files.MovingPill(if (selected) nav.activeInk else nav.ink, small = false, Modifier.graphicsLayer { alpha = labels })
            // The count on a pill: a faint wash of the row's own ink, so it holds on the chip, a hover and a scene alike.
            if (count != null && count > 0) {
                val countInk = if (selected) nav.activeInk else nav.inkMuted
                Box(
                    Modifier.graphicsLayer { alpha = labels }.height(20.dp).widthIn(min = 20.dp).clip(RoundedCornerShape(50))
                        .background(countInk.copy(alpha = 0.1f)).padding(horizontal = 7.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("$count", color = countInk, fontSize = 12.sp, lineHeight = 12.sp, maxLines = 1) }
            }
        }
        // Rail: the name shows beside a hovered icon. Inside the row, so it takes no room in the
        // sidebar's column (whose spacing would otherwise push every row below it down).
        if (!full && hovered) {
            val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.roundToPx() }
            androidx.compose.ui.window.Popup(popupPositionProvider = remember(gap) { BesideRow(gap) }) {
                Text(label, color = c.inkInverted, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.ink).padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
}

/** A popup [gap] px to the right of its row, centred on it. */
private class BesideRow(private val gap: Int) : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ) = androidx.compose.ui.unit.IntOffset(anchorBounds.right + gap, anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2)
}

/**
 * A sidebar row's or tile's fill: the selected chip and the hover tint, each fading on its own.
 * One colour animated straight from the opaque chip to a clear tint passes through a lighter grey
 * than either, which made the row being left and the row being chosen flash on every switch.
 */
@Composable
private fun Modifier.navFill(selected: Boolean, hovered: Boolean, rest: androidx.compose.ui.graphics.Color): Modifier {
    val nav = com.iambishistha.omanote.ui.theme.rememberNavColors()
    val spec = androidx.compose.animation.core.tween<Float>(com.iambishistha.omanote.ui.theme.Motion.FAST, easing = com.iambishistha.omanote.ui.theme.Motion.EaseOut)
    val chip by androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0f, spec, label = "side-chip")
    val tint by androidx.compose.animation.animateColorAsState(
        if (hovered && !selected) nav.hover else rest,
        androidx.compose.animation.core.tween(com.iambishistha.omanote.ui.theme.Motion.FAST, easing = com.iambishistha.omanote.ui.theme.Motion.EaseOut),
        label = "side-tint",
    )
    val active = nav.active
    return drawBehind {
        drawRect(tint)
        if (chip > 0f) drawRect(active.copy(alpha = active.alpha * chip))
    }
}
