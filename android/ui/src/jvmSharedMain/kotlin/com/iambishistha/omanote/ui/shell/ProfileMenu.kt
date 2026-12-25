package com.iambishistha.omanote.ui.shell

import androidx.compose.foundation.horizontalScroll
import com.iambishistha.omanote.ui.scene.sceneSwatchFrame

import com.iambishistha.omanote.ui.components.DrawerRow
import com.iambishistha.omanote.ui.components.drawerPanel

import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Motion

/** ProfileMenuButton's default avatar: a filled circle with a head and shoulders. */
@Composable
fun DefaultAvatar(modifier: Modifier = Modifier) {
    val c = Omanote.colors
    val mark = androidx.compose.runtime.remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString(OMANOTE_MARK).toPath() }
    Canvas(modifier) {
        // A faded wash of the brand green, the mark on it in the green itself.
        drawCircle(com.iambishistha.omanote.ui.theme.BrandCta.copy(alpha = if (c.ink.luminance() > 0.5f) 0.22f else 0.12f))
        // The mark spans 22.7..109.6 in its own box (centre 66.15); draw it at 56% of the circle.
        val scale = size.minDimension * 0.56f / 86.87f
        val centre = size.minDimension / 2f
        withTransform({
            translate(centre - 66.15f * scale, centre - 66.15f * scale)
            scale(scale, scale, androidx.compose.ui.geometry.Offset.Zero)
        }) { drawPath(mark, com.iambishistha.omanote.ui.theme.BrandCta) }
    }
}

/** omanote's mark (public/mark.svg): two circles and the slanted line, without the badge. */
private const val OMANOTE_MARK = "M66.1544 22.7197C90.1427 22.7197 109.59 42.166 109.59 66.1543C109.59 90.1427 90.1428 109.59 66.1544 109.59C42.1661 109.59 22.7198 90.1426 22.7198 66.1543C22.72 42.1661 42.1662 22.7199 66.1544 22.7197ZM66.1544 29.4023C45.8567 29.4025 29.4026 45.8567 29.4024 66.1543C29.4024 86.4521 45.8566 102.907 66.1544 102.907C86.4523 102.907 102.907 86.4522 102.907 66.1543C102.907 57.1268 99.6502 48.8615 94.2501 42.4639L85.501 51.2129C88.8625 55.393 90.8751 60.7038 90.8751 66.4854C90.8749 79.9556 79.9556 90.8748 66.4854 90.875C53.0151 90.875 42.0949 79.9557 42.0948 66.4854C42.0948 53.0149 53.015 42.0947 66.4854 42.0947C71.7638 42.0948 76.6501 43.7722 80.6417 46.6221L89.4971 37.7666C83.1492 32.5409 75.0184 29.4023 66.1544 29.4023ZM55.9766 80.7373C58.9162 82.9083 62.5506 84.1934 66.4854 84.1934C76.2651 84.1932 84.1933 76.265 84.1934 66.4854C84.1934 62.5505 82.9084 58.9162 80.7374 55.9766L55.9766 80.7373ZM66.4854 48.7773C56.7055 48.7773 48.7774 56.7055 48.7774 66.4854C48.7775 69.9135 49.7519 73.1138 51.4385 75.8252L75.8253 51.4385C73.1139 49.7518 69.9136 48.7774 66.4854 48.7773Z"

/** SimpleRouteCloseNav: on Explore and Insights the nav is one close button at the right. */
@Composable
fun CloseNav(label: String, modifier: Modifier = Modifier, onClose: () -> Unit) = com.iambishistha.omanote.ui.theme.ChromeColors { CloseNavContent(label = label, modifier = modifier, onClose = onClose) }

@Composable
private fun CloseNavContent(label: String, modifier: Modifier = Modifier, onClose: () -> Unit) {
    val c = Omanote.colors
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
        Box(
            Modifier
                .size(48.dp)
                .shadow(6.dp, CircleShape, ambientColor = c.ink.copy(alpha = 0.06f), spotColor = c.ink.copy(alpha = 0.06f))
                .clip(CircleShape)
                // Fully opaque, the icon in full ink: it never fades into the page behind it.
                .background(com.iambishistha.omanote.ui.theme.LocalBaseColors.current.surface)
                .border(1.dp, c.line, CircleShape)
                .clickable(onClick = onClose)
                .semantics { contentDescription = label; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(Phosphor.X, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp)) }
    }
}

private const val SITE = "https://omanote.com"

/**
 * The mobile "Profile options" drawer (ProfileMenuButton on a phone): Explore, Settings, Learn more,
 * the theme toggle, and the version. There is no account, so no name, sign-out or feedback rows.
 */
@Composable
fun AvatarSheet(
    counts: SectionCounts, themeMode: String, onThemeMode: (String) -> Unit, version: String, onOpen: (Route) -> Unit, onDismiss: () -> Unit, visible: Boolean = true,
    /** The background scene, picked right here as on the site's footer; null leaves the swatches out. */
    scene: String? = null, texture: String = "grain", onScene: (String) -> Unit = {},
    /** "Start walkthrough"; null leaves the row out. [tourHidden] puts it in Learn more instead of the main list. */
    onStartTour: (() -> Unit)? = null, tourHidden: Boolean = false, onHideTour: () -> Unit = {},
    /** The desktop's sidebar already lists the sections, so its profile menu leaves them out. */
    sectionsInSidebar: Boolean = false,
) = if (com.iambishistha.omanote.platform.isDesktop) {
    if (visible) DesktopProfileMenu(counts, themeMode, onThemeMode, version, onOpen, onDismiss, scene, texture, onScene, onStartTour, sectionsInSidebar) else Unit
} else com.iambishistha.omanote.ui.theme.OverlayColors { AvatarSheetContent(counts = counts, themeMode = themeMode, onThemeMode = onThemeMode, version = version, onOpen = onOpen, onDismiss = onDismiss, visible = visible, scene = scene, texture = texture, onScene = onScene, onStartTour = onStartTour, tourHidden = tourHidden, onHideTour = onHideTour) }

@Composable
private fun AvatarSheetContent(counts: SectionCounts, themeMode: String, onThemeMode: (String) -> Unit, version: String, onOpen: (Route) -> Unit, onDismiss: () -> Unit, visible: Boolean, scene: String?, texture: String, onScene: (String) -> Unit, onStartTour: (() -> Unit)?, tourHidden: Boolean, onHideTour: () -> Unit) {
    val c = Omanote.colors
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var learnMore by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    BackHandler(enabled = visible) { if (learnMore) learnMore = false else onDismiss() }
    Box(Modifier.fillMaxSize()) {
        // The backdrop fades; the sheet rises on the drawer curve and leaves faster than it came.
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(Motion.SLOW, easing = Motion.EaseOut)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(Motion.BASE, easing = Motion.EaseOut)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = com.iambishistha.omanote.ui.components.DRAWER_DIM))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(450, easing = Motion.Drawer)) { it },
            exit = androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(Motion.BASE, easing = Motion.EaseOut)) { it },
        ) {
        Column(
            Modifier
                .semantics { contentDescription = "Sections and settings" }
                .drawerPanel(),
        ) {
            if (learnMore) {
                MenuItem(Phosphor.CaretLeft, "Learn more", { learnMore = false })
                Divider()
                MenuItem(Phosphor.BookOpen, "Guide", { onOpen(Route.Guide()) })
                MenuItem(Phosphor.Sparkle, "What's new", { onOpen(Route.Updates) })
                if (onStartTour != null && tourHidden) MenuItem(Phosphor.Signpost, "Start walkthrough", { onDismiss(); onStartTour() })
                Divider()
                MenuItem(Phosphor.Shield, "Privacy policy", { onDismiss(); uri.openUri("$SITE/privacy") }) { Icon(Phosphor.ArrowSquareOut, null, tint = c.inkFaint, modifier = Modifier.size(16.dp)) }
                MenuItem(Phosphor.Scroll, "Terms of service", { onDismiss(); uri.openUri("$SITE/terms") }) { Icon(Phosphor.ArrowSquareOut, null, tint = c.inkFaint, modifier = Modifier.size(16.dp)) }
            } else {
                SyncRows(onOpen)
                Divider()
                // Every section; Todos and Events with a quiet count (left out when there is nothing).
                MenuItem(Phosphor.CheckSquare, "Todos", { onOpen(Route.Todos()) }) { CountText(counts.openTodos, "open") }
                MenuItem(Phosphor.FileText, "Notes", { onOpen(Route.Notes()) })
                MenuItem(Phosphor.BookmarkSimple, "Bookmarks", { onOpen(Route.Bookmarks()) })
                MenuItem(Phosphor.CalendarDots, "Events", { onOpen(Route.Events) }) { CountText(counts.eventsThisWeek, "this week") }
                MenuItem(Phosphor.Newspaper, "Pages", { onOpen(Route.Pages) })
                MenuItem(Phosphor.Copy, "Files", { onOpen(Route.Files) }) { MovingText() }
                MenuItem(Phosphor.Hash, "Tags", { onOpen(Route.Explore()) })
                Divider()
                // On the main list so people see it; Hide (a word: an × in a menu reads as "close") moves it into Learn more.
                if (onStartTour != null && !tourHidden) MenuItem(Phosphor.Signpost, "Start walkthrough", { onDismiss(); onStartTour() }) {
                    Text("Hide", Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).clickable(onClick = onHideTour).padding(horizontal = 6.dp, vertical = 4.dp), color = c.inkFaint, fontSize = 13.sp)
                }
                MenuItem(Phosphor.Trash, "Trash", { onOpen(Route.Trash) })
                MenuItem(Phosphor.GearSix, "Settings", { onOpen(Route.Settings) })
                MenuItem(Phosphor.Info, "Learn more", { learnMore = true }) { Icon(Phosphor.CaretRight, null, tint = c.inkFaint, modifier = Modifier.size(18.dp)) }
                Divider()
                // Appearance, one tap away instead of in Settings: rows like the others, the control at the right.
                SettingRow(Phosphor.Palette, "Theme") {
                    com.iambishistha.omanote.ui.components.ChromeSegmented(
                        items = THEME_OPTIONS.map { com.iambishistha.omanote.ui.components.ChromeSegment(it.mode, icon = it.icon, description = it.description) },
                        activeKey = themeMode,
                        onChange = onThemeMode,
                        label = "Theme",
                        height = 36.dp,
                    )
                }
                if (scene != null) {
                    // The swatches (as on the site's footer) scroll when they don't all fit, opening on the chosen one.
                    SettingRow(Phosphor.Image, "Background") {
                        val scroll = androidx.compose.foundation.rememberScrollState()
                        val step = with(androidx.compose.ui.platform.LocalDensity.current) { 44.dp.roundToPx() }
                        val index = (listOf("none") + com.iambishistha.omanote.ui.scene.SCENES.map { it.id }).indexOf(scene).coerceAtLeast(0)
                        androidx.compose.runtime.LaunchedEffect(Unit) { scroll.scrollTo((step * index - step).coerceAtLeast(0)) }
                        // The pill fills the room after the label; the circles scroll inside it.
                        Box(Modifier.fillMaxWidth().sceneSwatchFrame()) {
                            Box(Modifier.horizontalScroll(scroll)) {
                                com.iambishistha.omanote.ui.scene.SceneSwatches(scene, texture, onScene, framed = false)
                            }
                        }
                    }
                }
                if (version.isNotEmpty()) {
                    Divider()
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(c.surfaceMuted).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("omanote", Modifier.weight(1f), color = c.ink, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text(if (version.startsWith("v")) version else "v$version", Modifier.clickable { onOpen(Route.Updates) }, color = c.inkFaint, fontSize = 12.sp)
                    }
                }
            }
        }
        }
    }
}

/**
 * The desktop's profile menu: a small menu at the profile, not a drawer. Appearance first, then
 * help and the policies; the sections only when there's no sidebar showing them.
 */
@Composable
private fun DesktopProfileMenu(
    counts: SectionCounts, themeMode: String, onThemeMode: (String) -> Unit, version: String, onOpen: (Route) -> Unit, onDismiss: () -> Unit,
    scene: String?, texture: String, onScene: (String) -> Unit, onStartTour: (() -> Unit)?, sectionsInSidebar: Boolean,
) = com.iambishistha.omanote.platform.AnchoredMenu("Profile", onDismiss, width = 320.dp) {
    val c = Omanote.colors
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Column(Modifier.padding(horizontal = 6.dp)) {
        SyncRows(onOpen)
        Divider()
        if (!sectionsInSidebar) {
            MenuItem(Phosphor.CheckSquare, "Todos", { onOpen(Route.Todos()) }) { CountText(counts.openTodos, "open") }
            MenuItem(Phosphor.FileText, "Notes", { onOpen(Route.Notes()) })
            MenuItem(Phosphor.BookmarkSimple, "Bookmarks", { onOpen(Route.Bookmarks()) })
            MenuItem(Phosphor.CalendarDots, "Events", { onOpen(Route.Events) }) { CountText(counts.eventsThisWeek, "this week") }
            MenuItem(Phosphor.Newspaper, "Pages", { onOpen(Route.Pages) })
            MenuItem(Phosphor.Copy, "Files", { onOpen(Route.Files) }) { MovingText() }
            MenuItem(Phosphor.Hash, "Tags", { onOpen(Route.Explore()) })
            MenuItem(Phosphor.Trash, "Trash", { onOpen(Route.Trash) })
            MenuItem(Phosphor.GearSix, "Settings", { onOpen(Route.Settings) })
            Divider()
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Theme", Modifier.weight(1f), color = c.ink, fontSize = 14.sp)
            com.iambishistha.omanote.ui.components.ChromeSegmented(
                items = THEME_OPTIONS.map { com.iambishistha.omanote.ui.components.ChromeSegment(it.mode, icon = it.icon, description = it.description) },
                activeKey = themeMode,
                onChange = onThemeMode,
                label = "Theme",
                height = 32.dp,
            )
        }
        if (scene != null) {
            Text("Background", Modifier.padding(start = 8.dp, top = 6.dp, bottom = 4.dp), color = c.ink, fontSize = 14.sp)
            Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp).sceneSwatchFrame()) {
                Box(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
                    com.iambishistha.omanote.ui.scene.SceneSwatches(scene, texture, onScene, framed = false)
                }
            }
        }
        Divider()
        MenuItem(Phosphor.BookOpen, "Guide", { onOpen(Route.Guide()) })
        MenuItem(Phosphor.Sparkle, "What's new", { onOpen(Route.Updates) })
        if (onStartTour != null) MenuItem(Phosphor.Signpost, "Start walkthrough", { onDismiss(); onStartTour() })
        Divider()
        MenuItem(Phosphor.Shield, "Privacy policy", { onDismiss(); uri.openUri("$SITE/privacy") }) { Icon(Phosphor.ArrowSquareOut, null, tint = c.inkFaint, modifier = Modifier.size(14.dp)) }
        MenuItem(Phosphor.Scroll, "Terms of service", { onDismiss(); uri.openUri("$SITE/terms") }) { Icon(Phosphor.ArrowSquareOut, null, tint = c.inkFaint, modifier = Modifier.size(14.dp)) }
        if (version.isNotEmpty()) {
            Text(
                "omanote " + (if (version.startsWith("v")) version else "v$version"),
                Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp).clickable { onDismiss(); onOpen(Route.Updates) },
                color = c.inkFaint, fontSize = 12.sp,
            )
        }
    }
}

/** How far files on their way have come, where a section's count would be. */
@Composable
private fun MovingText() {
    val now = com.iambishistha.omanote.ui.files.LocalMovingFiles.current.collectAsState().value ?: return
    Text(now.short, color = Omanote.colors.inkFaint, fontSize = 13.sp)
}

@Composable
private fun CountText(n: Int, suffix: String? = null) {
    if (n <= 0) return
    Text(if (suffix != null) "$n $suffix" else "$n", color = Omanote.colors.inkFaint, fontSize = 13.sp)
}

/**
 * Sync at the top of the profile menu: each paired device, whether it's connected and when it last
 * synced; with none, Pair a device. Either opens Settings, where sync lives.
 */
@Composable
private fun SyncRows(onOpen: (Route) -> Unit) {
    val c = Omanote.colors
    val sync = com.iambishistha.omanote.ui.sync.LocalSyncMark.current
    val now = com.iambishistha.omanote.ui.components.LocalClock.current.now()
    if (sync.devices.isEmpty()) {
        MenuItem(Phosphor.Monitor, "Pair a device to sync", { onOpen(Route.Settings) })
        return
    }
    for (d in sync.devices) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onOpen(Route.Settings) }
                .semantics(mergeDescendants = true) {}.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box {
                Icon(Phosphor.Monitor, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(20.dp))
                // The avatar's dot: green while connected to this one, grey when not.
                Box(Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.surface).padding(1.5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (d.connected) c.successSolid else c.inkFaint))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(d.name, color = c.ink, fontSize = 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(com.iambishistha.omanote.ui.sync.deviceStatus(d, now), color = c.inkFaint, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Omanote.colors.line))
}

private data class ThemeOption(val mode: String, val label: String, val description: String, val icon: ImageVector)

private val THEME_OPTIONS = listOf(
    ThemeOption("system", "Auto", com.iambishistha.omanote.platform.forDevice("Follow your phone's theme", "Follow your computer's theme"), Phosphor.Monitor),
    ThemeOption("light", "Light", "Use light theme", Phosphor.Sun),
    ThemeOption("dark", "Dark", "Use dark theme", Phosphor.Moon),
)

/** A drawer row that holds a control instead of opening something: icon and label, the control after. */
@Composable
private fun SettingRow(icon: ImageVector, label: String, control: @Composable () -> Unit) {
    val c = Omanote.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(20.dp))
        Text(label, color = c.ink, fontSize = 16.sp, maxLines = 1)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { control() }
    }
}

/** Settings' Theme control: three equal segments, the chrome bead sliding to the chosen one. Full width
 *  and unpadded, like the other segmented rows in Settings: the row it sits in owns the spacing. */
@Composable
fun ThemeToggle(themeMode: String, onThemeMode: (String) -> Unit) {
    com.iambishistha.omanote.ui.components.ChromeSegmented(
        items = THEME_OPTIONS.map { com.iambishistha.omanote.ui.components.ChromeSegment(it.mode, it.label, it.icon, it.description) },
        activeKey = themeMode,
        onChange = onThemeMode,
        label = "Theme",
        modifier = Modifier.fillMaxWidth(),
        fill = true,
        height = 40.dp,
    )
}

/** A profile drawer row: the shared [DrawerRow]. */
@Composable
fun MenuItem(icon: ImageVector, label: String, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) =
    DrawerRow(icon, label, onClick, trailing = trailing)
