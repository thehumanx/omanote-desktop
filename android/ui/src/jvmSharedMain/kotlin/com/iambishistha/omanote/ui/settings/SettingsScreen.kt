package com.iambishistha.omanote.ui.settings

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.drawBehind
import com.iambishistha.omanote.ui.components.fadingVerticalScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.iambishistha.omanote.domain.SCENE_GRAINS
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.DEFAULT_SNOOZE_MINUTES
import com.iambishistha.omanote.domain.REMINDER_LEAD_MINUTES
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.icons.Phosphor
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import com.iambishistha.omanote.ui.shell.BottomNavClearance
import com.iambishistha.omanote.ui.shell.ThemeToggle
import com.iambishistha.omanote.ui.theme.Omanote
import java.util.Locale
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.flow.first

/** settings-screen-helpers' formatLeadMinutesLabel. */
fun formatLeadMinutesLabel(minutes: Int) = if (minutes == 0) "At the due time" else "$minutes minutes earlier"

private fun megabytes(bytes: Long) = String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)

/**
 * SettingsScreen.tsx's settings that apply on a phone (there's no account or desktop chrome here),
 * grouped into cards: Appearance, Todos, Links, Reminders, Sync, Your data and Crash log.
 */
@Composable
fun SettingsScreen(
    model: SettingsModel,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onOpenBackground: () -> Unit = {},
    reminderStatus: ReminderStatus? = null,
    onResetTips: (() -> Unit)? = null,
    /** Settings → Sync's rows (direct sync with paired devices); none in tests that don't need it. */
    sync: (@Composable ColumnScope.() -> Unit)? = null,
    /** Settings → Google Calendar's rows; null where this build can't sign in to Google. */
    calendar: (@Composable ColumnScope.() -> Unit)? = null,
    /** The group to open at ([SettingsPane.key]), when something elsewhere led here; [onOpened] once it's there. */
    openAt: String? = null,
    onOpened: () -> Unit = {},
) {
    val c = Omanote.colors
    val settings by model.settings.collectAsState()
    val status by model.status.collectAsState()
    val busy by model.busy.collectAsState()
    // Read off the UI thread: it adds up every saved image, which grows with the library.
    val storage by androidx.compose.runtime.produceState<Pair<Long, Long>?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { model.storageBytes() }
    }
    val updates = com.iambishistha.omanote.ui.update.LocalUpdates.current
    val panes = buildList<SettingsPane> {
        add(SettingsPane("you", "You", com.iambishistha.omanote.ui.icons.Phosphor.User) {
            Item(null) { com.iambishistha.omanote.ui.profile.ProfilePhotoField() }
            Item(null) { com.iambishistha.omanote.ui.onboarding.NameField(settings.displayName, model::setDisplayName, label = "Your name", hint = "Shown in the greeting on your canvas.") }
            onResetTips?.let { reset ->
                Item("Show tips again", "The first-use tips come back as you go.") { OButton("Show tips", reset) }
            }
        })
        add(SettingsPane("appearance", "Appearance", com.iambishistha.omanote.ui.icons.Phosphor.Palette) {
            Item("Theme") { ThemeToggle(settings.themeMode, model::setThemeMode) }
            Item("Typography", FONT_OPTIONS.first { it.first == settings.fontFamily }.third) {
                com.iambishistha.omanote.ui.components.ChromeSegmented(
                    items = FONT_OPTIONS.map { com.iambishistha.omanote.ui.components.ChromeSegment(it.first, it.second) },
                    activeKey = settings.fontFamily,
                    onChange = model::setFontFamily,
                    label = "Typography",
                    modifier = Modifier.fillMaxWidth(),
                    fill = true,
                    height = 40.dp,
                )
            }
            // One row that opens the full-screen previewer (spec 2026-11-20-android-background-previewer);
            // the texture is chosen there, its strength here.
            BackgroundRow(settings.backgroundScene, settings.texture, onOpenBackground)
            if (settings.texture != "plain") Item(null) {
                com.iambishistha.omanote.ui.components.StepSlider(SCENE_GRAINS, settings.sceneGrain, model::setSceneGrain, label = "Texture strength", short = { GRAIN_LABELS.getValue(it) })
            }
            // The desktop sidebar's sections (spec 2026-12-11-zen-shell-design); the phone has none.
            if (com.iambishistha.omanote.platform.isDesktop) Item("Sidebar", SIDEBAR_HINTS.getValue(settings.sidebarStyle)) {
                com.iambishistha.omanote.ui.components.ChromeSegmented(
                    items = listOf("list" to "List", "tiles" to "Tiles").map { com.iambishistha.omanote.ui.components.ChromeSegment(it.first, it.second) },
                    activeKey = settings.sidebarStyle,
                    onChange = model::setSidebarStyle,
                    label = "Sidebar",
                    modifier = Modifier.fillMaxWidth(),
                    fill = true,
                    height = 40.dp,
                    segmentRole = androidx.compose.ui.semantics.Role.RadioButton,
                )
            }
            SwitchItem("Blur at the edges", "Lists blur as they fade out at the top and bottom of the screen. When off, they only fade.", settings.edgeBlur, model::setEdgeBlur)
        })
        add(SettingsPane("canvas", "Canvas", com.iambishistha.omanote.ui.icons.Phosphor.SquaresFour) {
            SwitchItem(
                "Folder names",
                "Each folder's items sit under its name, which opens the folder. When off, they're set apart by a little space, and folders open from " + com.iambishistha.omanote.platform.forDevice("Todos, Notes and Bookmarks.", "the sidebar's Todos, Notes and Bookmarks."),
                settings.showFolderTitles, model::setShowFolderTitles,
            )
            SwitchItem(com.iambishistha.omanote.platform.forDevice("Tap anywhere on a todo to tick it", "Click anywhere on a todo to tick it"), "When off, only the circle ticks a todo.", settings.completeTodoOnRowClick, model::setCompleteTodoOnRowClick)
        })
        add(SettingsPane("links", "Links", com.iambishistha.omanote.ui.icons.Phosphor.LinkSimple) {
            Item("Link style", LINK_STYLE_HINTS.getValue(settings.linkStyle)) {
                com.iambishistha.omanote.ui.components.ChromeSegmented(
                    items = listOf("link" to "Link", "compact" to "Compact", "card" to "Card").map { com.iambishistha.omanote.ui.components.ChromeSegment(it.first, it.second) },
                    activeKey = settings.linkStyle,
                    onChange = model::setLinkStyle,
                    label = "Link style",
                    modifier = Modifier.fillMaxWidth(),
                    fill = true,
                    height = 40.dp,
                    segmentRole = androidx.compose.ui.semantics.Role.RadioButton,
                )
            }
            // Desktop links open in the browser: there is no in-app sheet to choose.
            SwitchItem(
                "Open links in app",
                if (com.iambishistha.omanote.platform.isDesktop) "Web links open in a panel beside your canvas, with Open in browser one click away. When off, they open in your default browser."
                else "Web links open in a sheet inside omanote, with Open in browser one tap away. When off, they open in your default browser.",
                settings.openLinksInApp, model::setOpenLinksInApp,
            )
        })
        add(SettingsPane("reminders", "Reminders", com.iambishistha.omanote.ui.icons.Phosphor.Bell) {
            Item("Reminder timing", formatLeadMinutesLabel(settings.reminderLeadMinutes)) {
                com.iambishistha.omanote.ui.components.StepSlider(REMINDER_LEAD_MINUTES, settings.reminderLeadMinutes, model::setReminderLead, label = "Reminder timing", short = { if (it == 0) "On time" else "$it min" }, describe = ::formatLeadMinutesLabel)
            }
            Item("Default snooze", "${settings.defaultSnoozeMinutes} minutes") {
                com.iambishistha.omanote.ui.components.StepSlider(DEFAULT_SNOOZE_MINUTES, settings.defaultSnoozeMinutes, model::setDefaultSnooze, label = "Default snooze", short = { "$it min" }, describe = { "$it minutes" })
            }
            reminderStatus?.let { Item(null) { ReminderStatusPanel(it) } }
        })
        sync?.let { add(SettingsPane("sync", "Sync", com.iambishistha.omanote.ui.icons.Phosphor.Monitor, it)) }
        calendar?.let { add(SettingsPane("calendar", "Google Calendar", com.iambishistha.omanote.ui.icons.Phosphor.CalendarDots, it)) }
        add(SettingsPane("data", "Your data", com.iambishistha.omanote.ui.icons.Phosphor.HardDrive) {
            Item("Export", com.iambishistha.omanote.platform.forDevice("Save everything to a file you can keep or move to another phone.", "Save everything to a file you can keep or move to another device.") + " Files you've sent or received aren't in it. Inside, omanote.html shows it all in any browser. The file isn't encrypted, so keep it somewhere safe.") {
                OButton(if (busy) "Preparing…" else "Export", onExport, enabled = !busy)
            }
            Item("Import", "Bring back items from a file you exported.") {
                OButton(if (busy) "Importing…" else "Import", onImport, enabled = !busy)
                status?.let { Text(it, color = c.inkMuted, fontSize = 13.sp, lineHeight = 20.sp) }
            }
            Item("Storage") {
                Text(storage?.let { "Database ${megabytes(it.first)} · Images ${megabytes(it.second)}" } ?: "Adding it up…", color = c.inkMuted, fontSize = 14.sp)
            }
        })
        add(SettingsPane("about", if (updates != null) "About" else "Crash log", com.iambishistha.omanote.ui.icons.Phosphor.Info) {
            if (updates != null) AboutItems(updates)
            Item(if (updates != null) "Crash log" else null) {
            val crash by model.crash.collectAsState()
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            var copied by remember { mutableStateOf(false) }
            val entry = crash
            if (entry == null) {
                Text(com.iambishistha.omanote.platform.forDevice("No crashes recorded on this phone.", "No crashes recorded on this computer."), color = c.inkFaint, fontSize = 14.sp)
            } else {
                val (text, at) = entry
                val zone = com.iambishistha.omanote.ui.components.LocalClock.current.zone
                val whenLabel = at?.let { java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a", java.util.Locale.ENGLISH).format(java.time.Instant.ofEpochMilli(it).atZone(zone)) }
                Text(
                    (if (whenLabel != null) "omanote last crashed on $whenLabel. " else "") + com.iambishistha.omanote.platform.forDevice("The log stays on this phone. Copy it to send it along with a bug report.", "The log stays on this computer. Copy it to send it along with a bug report."),
                    color = c.inkFaint, fontSize = 14.sp, lineHeight = 22.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OButton(if (copied) "Copied" else "Copy crash log", { clipboard.setText(androidx.compose.ui.text.AnnotatedString(text)); copied = true })
                    OButton("Clear", { model.clearCrashLog(); copied = false }, variant = com.iambishistha.omanote.ui.components.ButtonVariant.Ghost)
                }
            }
            }
        })
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // Room for the groups' list beside a group (a computer's window): one group at a time.
        // Narrower, every group on one page, as on a phone.
        if (maxWidth >= SPLIT_MIN) SplitSettings(panes, openAt, onOpened) else StackedSettings(panes, openAt, onOpened)
    }
}

/** One group of settings: its place in the list, its name and icon, and its items. */
private class SettingsPane(val key: String, val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val content: @Composable ColumnScope.() -> Unit)

/** Wide enough for the groups' list beside the chosen group. */
private val SPLIT_MIN = 600.dp

/** Every group on one scrolling page. */
@Composable
private fun StackedSettings(panes: List<SettingsPane>, openAt: String?, onOpened: () -> Unit) {
    // The first screenful composes at once; each group below it one frame later. All of them in one
    // frame cost a 60-80 ms stall on opening. Coming back to a scrolled spot shows them all at once,
    // or the saved scroll would be cut short by a page that isn't all there yet.
    val scroll = androidx.compose.foundation.rememberScrollState()
    var shown by remember { androidx.compose.runtime.mutableIntStateOf(if (scroll.value > 0) Int.MAX_VALUE else 2) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (shown < panes.size) { androidx.compose.runtime.withFrameNanos { }; shown++ }
    }
    val target = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(openAt) {
        if (openAt == null) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { shown >= panes.size }.first { it }
        androidx.compose.runtime.withFrameNanos { }
        target.bringIntoView()
        onOpened()
    }
    Column(Modifier.fillMaxSize().fadingVerticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = BottomNavClearance + 32.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        panes.forEachIndexed { i, pane -> if (i < shown) Group(pane.title, if (pane.key == openAt) Modifier.bringIntoViewRequester(target) else Modifier, pane.content) }
    }
}

/**
 * Laid out as an open folder is (FolderGallery's split): the groups listed down the left like the
 * folders, the chosen one in the card beside them, scrolling on its own under its name.
 */
@Composable
private fun SplitSettings(panes: List<SettingsPane>, openAt: String?, onOpened: () -> Unit) {
    val c = Omanote.colors
    var chosen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(openAt ?: panes.first().key) }
    androidx.compose.runtime.LaunchedEffect(openAt) { if (openAt != null) { chosen = openAt; onOpened() } }
    val pane = panes.firstOrNull { it.key == chosen } ?: panes.first()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val listWidth = (maxWidth * 0.3f).coerceIn(LIST_MIN, com.iambishistha.omanote.ui.folders.SPLIT_LIST)
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.width(listWidth).fillMaxHeight().verticalScroll(androidx.compose.foundation.rememberScrollState()).semantics { contentDescription = "Settings groups" }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (p in panes) {
                    val on = p.key == pane.key
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.Radius.md))
                            .background(if (on) com.iambishistha.omanote.ui.theme.selectedRowFill() else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(selected = on, role = androidx.compose.ui.semantics.Role.Tab) { chosen = p.key }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) { PaneName(p, if (on) c.ink else c.inkMuted) }
                }
            }
            val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
            Column(Modifier.weight(1f).fillMaxHeight().clip(shape).background(com.iambishistha.omanote.ui.folders.paneFill()).semantics { contentDescription = "Settings details" }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { PaneName(pane, c.ink) }
                // Each group keeps its own place: switching back finds it where it was left.
                androidx.compose.runtime.key(pane.key) {
                    Column(Modifier.fillMaxWidth().weight(1f).fadingVerticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 16.dp)) { androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.components.LocalOnGreyCard provides true) { pane.content(this) } }
                }
            }
        }
    }
}

/** A group's icon and name, as a folder's row has them. */
@Composable
private fun PaneName(pane: SettingsPane, ink: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.Icon(pane.icon, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp)) }
    Text(pane.title, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
}

/** The groups' list in the narrowest split. */
private val LIST_MIN = 176.dp

/** The web's font options: the label and what it means. */
private val FONT_OPTIONS = listOf(
    Triple("sans", "Sans", "Lato throughout"),
    Triple("serif", "Serif", "Solway throughout"),
    Triple("both", "Serif titles", "Solway headings, Lato body"),
)

/** A group: its name, then a card of [content]'s items with hairlines between them. */
/** Settings → About on a computer: the version, updates, and the AppImage's menu entry. */
@Composable
private fun ColumnScope.AboutItems(updates: com.iambishistha.omanote.ui.update.UpdatesHost) {
    val c = Omanote.colors
    val state by updates.state.collectAsState()
    val auto by updates.autoCheck.collectAsState()
    val canAddMenu by updates.canAddMenuEntry.collectAsState()
    Item("Version", "omanote ${updates.version}") {
        OButton(if (state is com.iambishistha.omanote.ui.update.UpdateState.Checking) "Checking…" else "Check for updates", updates::checkNow)
        when (val s = state) {
            is com.iambishistha.omanote.ui.update.UpdateState.Available -> Text("omanote ${s.release.version} is ready: choose Update ready at the bottom of the sidebar.", color = c.inkMuted, fontSize = 13.sp, lineHeight = 20.sp)
            is com.iambishistha.omanote.ui.update.UpdateState.Failed -> Text(s.message, color = c.inkMuted, fontSize = 13.sp, lineHeight = 20.sp)
            else -> Unit
        }
    }
    SwitchItem("Check for updates automatically", "When omanote opens and every few hours. It only downloads a public file from GitHub; nothing about you goes with it.", auto, updates::setAutoCheck)
    if (canAddMenu) Item("App menu", "Add omanote to your app menu, so you can open it like any other app.") {
        OButton("Add to app menu", updates::addMenuEntry)
    }
}

@Composable
private fun Group(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Omanote.colors
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.semantics { heading() }, color = c.ink, fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape), content = content)
    }
}

/** One setting in a group: its name and a line about it (or its current value), then the control. */
@Composable
internal fun ColumnScope.Item(title: String?, note: String? = null, /** What needs doing, in red before the note. */ warning: String? = null, control: @Composable ColumnScope.() -> Unit) {
    val c = Omanote.colors
    Column(Modifier.fillMaxWidth().itemRule().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (title != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (note != null || warning != null) Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        warning?.let { pushStyle(androidx.compose.ui.text.SpanStyle(color = c.dangerInk)); append(it); pop() }
                        note?.let { if (warning != null) append(" "); append(it) }
                    },
                    color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }
        control()
    }
}

/** Background: a thumbnail of the painting, its name and texture, and a chevron; it opens the previewer. */
@Composable
private fun ColumnScope.BackgroundRow(scene: String, texture: String, onOpen: () -> Unit) {
    val c = Omanote.colors
    val name = com.iambishistha.omanote.ui.scene.PREVIEW_OPTIONS[com.iambishistha.omanote.ui.scene.previewIndexOf(scene)].second
    val textureName = com.iambishistha.omanote.ui.scene.TEXTURE_LABELS.firstOrNull { it.first == texture }?.second
    // Off shows the texture too, so the summary names it (Plain is no texture).
    val summary = if (textureName == null || texture == "plain") name else "$name · $textureName"
    val thumb = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .itemRule()
            .clickable(onClick = onOpen)
            .semantics(mergeDescendants = true) { contentDescription = "Background, $summary"; role = androidx.compose.ui.semantics.Role.Button }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(width = 46.dp, height = 64.dp).clip(thumb).background(com.iambishistha.omanote.ui.theme.LocalBaseColors.current.canvas).border(1.dp, c.line, thumb),
        ) {
            if (scene != "none") com.iambishistha.omanote.ui.scene.SceneBackdrop(scene, com.iambishistha.omanote.ui.theme.LocalDarkTheme.current, thumb = true, texture = texture)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Background", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(summary, color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
        }
        androidx.compose.material3.Icon(com.iambishistha.omanote.ui.icons.Phosphor.CaretRight, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(18.dp))
    }
}

/** A setting that is on or off: the whole row toggles it. */
@Composable
internal fun ColumnScope.SwitchItem(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Omanote.colors
    Row(
        // One stop for a screen reader: the row is the switch (role, on/off), its own switch is silent.
        Modifier.fillMaxWidth().itemRule().toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(note, color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Box(Modifier.clearAndSetSemantics {}) { com.iambishistha.omanote.ui.components.OSwitch(checked, onChange, label = title) }
    }
}

/** A hairline above every item but the first in its card. */
@Composable
private fun Modifier.itemRule(): Modifier {
    val line = Omanote.colors.line
    return drawBehind { drawRect(line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
}

private val GRAIN_LABELS = mapOf("off" to "Off", "faint" to "Faint", "subtle" to "Subtle")

/** What the phone allows for reminders, shown under Notifications (the web shows its browser permission there). */
data class ReminderStatus(val notificationsOn: Boolean, val exactAllowed: Boolean, val onOpenNotifications: () -> Unit, val onAllowExact: (() -> Unit)?)

/**
 * What the phone allows for reminders, one row each: an icon, what it means for your reminders (in
 * red only when it's in the way), and either a quiet "On" or the button that fixes it.
 */
@Composable
private fun ReminderStatusPanel(status: ReminderStatus) {
    // On a computer reminders are its notifications while omanote is open; no alarm permission to grant.
    if (com.iambishistha.omanote.platform.isDesktop) {
        StatusRow(
            Phosphor.Bell, "Notifications",
            if (status.notificationsOn) "Reminders show as notifications while omanote is open." else "This computer can't show notifications (install libnotify), so reminders can't reach you.",
            good = status.notificationsOn,
            fix = null,
        )
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StatusRow(
            Phosphor.Bell, "Notifications",
            if (status.notificationsOn) "Reminders can reach you." else "Blocked, so reminders can't reach you.",
            good = status.notificationsOn,
            fix = if (status.notificationsOn) null else ("Turn on" to status.onOpenNotifications),
        )
        StatusRow(
            Phosphor.Clock, "Reminders on the minute",
            if (status.exactAllowed) "Reminders arrive on the minute." else "Off, so reminders may arrive a few minutes late.",
            good = status.exactAllowed,
            fix = status.onAllowExact?.takeIf { !status.exactAllowed }?.let { "Allow" to it },
        )
    }
}

@Composable
private fun StatusRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, note: String, good: Boolean, fix: Pair<String, () -> Unit>?) {
    val c = Omanote.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Neutral throughout (o-taste: neutral first, green sparingly); only the words that warn go red.
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(c.surfaceMuted),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(18.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(note, color = if (good) c.inkFaint else c.dangerInk, fontSize = 13.sp, lineHeight = 18.sp)
        }
        if (fix != null) {
            OButton(fix.first, fix.second)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Phosphor.Check, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(14.dp))
                Text("On", color = c.inkFaint, fontSize = 13.sp)
            }
        }
    }
}

/** What each link style looks like, under the Link style switch. */
private val SIDEBAR_HINTS = mapOf(
    "list" to "Sections are listed by name in the sidebar.",
    "tiles" to "Sections sit as tiles at the top of the sidebar, leaving room for open pages and pinned links.",
)

private val LINK_STYLE_HINTS = mapOf(
    "link" to "The site's icon and the title, underlined, like a link in text.",
    "compact" to "A small picture beside the site and title.",
    "card" to "A large picture with the title and description.",
)
