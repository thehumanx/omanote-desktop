package com.iambishistha.omanote.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.nucleusframework.application.Window
import dev.nucleusframework.application.nucleusApplication
import androidx.compose.ui.window.rememberWindowState
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.AppHost
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.platform.DesktopBackDispatcher
import com.iambishistha.omanote.platform.LocalDesktopBack
import com.iambishistha.omanote.ui.settings.ReminderStatus
import java.io.File
import kotlinx.coroutines.launch

/** Opens [uri] with the system: the default browser, the mail app. */
fun openWithSystem(uri: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(uri)) }
        .onFailure {
            val os = System.getProperty("os.name").orEmpty()
            val opener = when {
                os.startsWith("Mac", ignoreCase = true) -> "open"
                os.startsWith("Windows", ignoreCase = true) -> null
                else -> "xdg-open"
            }
            if (opener != null) runCatching { ProcessBuilder(opener, uri).start() }
        }
}

/**
 * The desktop's side of the app's root: web links open in the [panel] beside omanote (when the
 * setting is on and there's a web view), other links with the system; reminders are desktop notifications.
 */
class DesktopHost(
    private val graph: AppGraph,
    private val updates: com.iambishistha.omanote.ui.update.UpdatesHost? = null,
    private val panel: com.iambishistha.omanote.desktop.link.LinkPanelState? = null,
    private val webViewAvailable: () -> Boolean = { com.iambishistha.omanote.desktop.link.systemWebViewAvailable },
    private val system: (String) -> Unit = ::openWithSystem,
) : AppHost {
    override val uriHandler = object : UriHandler {
        override fun openUri(uri: String) {
            val target = com.iambishistha.omanote.desktop.link.linkTarget(uri, graph.userSettings.settings.value.openLinksInApp, panel != null && webViewAvailable())
            if (target == com.iambishistha.omanote.desktop.link.LinkTarget.PANEL) panel!!.open(uri) else system(uri)
        }
    }

    @Composable
    override fun Locals(content: @Composable () -> Unit) =
        CompositionLocalProvider(
            com.iambishistha.omanote.ui.profile.LocalDesktopProfilePhoto provides graph.profilePhotoFiles as com.iambishistha.omanote.data.profile.DesktopProfilePhoto?,
            com.iambishistha.omanote.ui.update.LocalUpdates provides updates,
            content = content,
        )

    @Composable
    override fun reminderStatus() = ReminderStatus(notificationsOn = canNotify, exactAllowed = true, onOpenNotifications = {}, onAllowExact = null)
}

/** The app's graph on [dir]: the same screens and data layer as the phone. */
fun desktopGraph(
    dir: File,
    notifier: com.iambishistha.omanote.desktop.reminders.ReminderNotifier = com.iambishistha.omanote.desktop.reminders.notifierFor(System.getProperty("os.name").orEmpty()),
    clock: com.iambishistha.omanote.domain.Clock = com.iambishistha.omanote.domain.SystemClock,
): AppGraph = AppGraph(DesktopPlatform(dir, notifier), desktopContainer(dir, clock)).also { graph ->
    graph.container.start()
    // Reminders run the graph's own actions (a fired one books the next), then pick up every open one.
    (graph.reminders as com.iambishistha.omanote.desktop.reminders.DesktopReminders).todoActions = graph.todoActions
    graph.container.scope.launch { runCatching { graph.reminders.rescheduleAll() } }
}

/**
 * Closing the window: sync, reminders and the app's own work stop and are waited for, then the
 * database closes (no background process left, nothing reading a closed database).
 */
suspend fun shutdown(graph: AppGraph) {
    (graph.sync as com.iambishistha.omanote.desktop.sync.DesktopSync).closeAndWait()
    (graph.reminders as com.iambishistha.omanote.desktop.reminders.DesktopReminders).close()
    graph.stopWork()
    graph.container.db.close()
}

/** Whether this desktop can show notifications (on Linux, libnotify's notify-send is installed). */
private val canNotify: Boolean by lazy {
    com.iambishistha.omanote.desktop.reminders.notificationsAvailable(System.getProperty("os.name").orEmpty(), System.getenv("PATH").orEmpty())
}

fun main() {
    // Before any window: docks and switchers find omanote's icon by this class. The main window is
    // Nucleus's (its web view lives only in a Nucleus window); the file pickers are still Java's.
    nameNucleusWindows(WINDOW_CLASS)
    nameWindowClass(WINDOW_CLASS)
    // Tiling Wayland compositors: without this the packaged app draws only part of its window.
    if (needsNonReparenting(System.getProperty("os.name").orEmpty(), System.getenv())) markNonReparenting()
    val dir = defaultDataDir()
    com.iambishistha.omanote.platform.RemoteImages.cache = com.iambishistha.omanote.platform.RemoteImageCache(java.io.File(dir, "image-cache"))
    val graph = desktopGraph(dir)
    // Sync runs while the window is open (spec "Sync runs").
    graph.sync.start()
    val scale = extraUiScale()
    // An update that installs closes omanote the normal way (below), so the database closes cleanly.
    val exitRequested = androidx.compose.runtime.mutableStateOf(false)
    // What to start after this copy has fully shut down (the updated omanote), never alongside it.
    var relaunch: List<String>? = null
    val updates = com.iambishistha.omanote.desktop.update.desktopUpdates(graph, graph.container.scope) { command ->
        relaunch = command
        exitRequested.value = true
    }
    updates.start()
    // The page's width as last dragged, kept across links and restarts.
    val windowPrefs = graph.platform.preferences("omanote.desktop")
    val panel = com.iambishistha.omanote.desktop.link.LinkPanelState(
        share = windowPrefs.getFloat("linkPanelShare", com.iambishistha.omanote.desktop.link.PANEL_SHARE),
        onShare = { windowPrefs.edit().putFloat("linkPanelShare", it).apply() },
    )
    // The sidebar as last folded or unfolded, kept across restarts.
    val sideCollapse = com.iambishistha.omanote.ui.shell.SideNavCollapse(windowPrefs.getBoolean("sideNavCollapsed", false)) {
        windowPrefs.edit().putBoolean("sideNavCollapsed", it).apply()
    }
    // The window's tabs: its open pages and pinned links, kept across restarts (this computer only).
    fun ids(key: String) = windowPrefs.getString(key, null).orEmpty().split(',').filter { it.isNotBlank() }
    val sideTabs = com.iambishistha.omanote.ui.shell.SideTabs(ids("openPages"), ids("pinnedLinks")) { pages, links ->
        windowPrefs.edit().putString("openPages", pages.joinToString(",")).putString("pinnedLinks", links.joinToString(",")).apply()
    }
    // The screen's width beside an open page, as last dragged, kept across restarts.
    val pageSplit = com.iambishistha.omanote.ui.shell.PageSplit(
        windowPrefs.getFloat("pageSplitLeft", com.iambishistha.omanote.ui.shell.PAGE_SPLIT_LEFT.value).dp,
    ) { windowPrefs.edit().putFloat("pageSplitLeft", it.value).apply() }
    // The link bar's pin: a page that isn't a bookmark yet is saved as one, then pinned.
    val linkPinning = com.iambishistha.omanote.desktop.link.LinkPinning(graph.repos.bookmarks.observeLive(), sideTabs) { url ->
        graph.bookmarkActions.create(com.iambishistha.omanote.data.bookmark.NewBookmark(url = url, createdDateKey = graph.todayTicker.todayKey.value))
            .also { graph.linkPreviews.fillBookmark(it) }
    }
    // The window's own overlays (its dialogs and menus), which Escape checks before closing a link.
    val overlays = com.iambishistha.omanote.platform.OverlayStack()
    // Nucleus would end the process itself when the window closes, skipping the shutdown below; and
    // its single-instance lock would stop the updated copy that an install starts (relaunch).
    // Nothing draws with Skia off the window's thread: a second thread in Skia's first-time setup
    // while the window starts crashes the whole app (docs/incidents.md, desktop 1.0.0 warm-up).
    nucleusApplication(exitProcessOnExit = false, enableSingleInstance = false) {
        // On the window's own thread, not the updater's.
        if (exitRequested.value) androidx.compose.runtime.LaunchedEffect(Unit) { exitApplication() }
        val back = remember { DesktopBackDispatcher() }
        Window(
            onCloseRequest = ::exitApplication,
            title = "omanote",
            icon = androidx.compose.ui.res.painterResource("omanote-icon.png"),
            state = rememberWindowState(size = DpSize(1100.dp * scale, 900.dp * scale)),
            // Escape is the phone's back gesture: it closes the innermost sheet, page or menu, then the open link.
            onPreviewKeyEvent = { e ->
                (e.type == KeyEventType.KeyDown && e.key == Key.Escape && com.iambishistha.omanote.desktop.link.escape(back, panel) { com.iambishistha.omanote.platform.layerOpen(overlays) }) ||
                    com.iambishistha.omanote.platform.KeyShortcuts.handler?.invoke(e) == true
            },
        ) {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * scale, density.fontScale),
                LocalDesktopBack provides back,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalSideNavCollapse provides sideCollapse,
                com.iambishistha.omanote.ui.shell.LocalSideTabs provides sideTabs,
                com.iambishistha.omanote.ui.shell.LocalPageSplit provides pageSplit,
            ) {
                // The page's bar and the line beside it in omanote's light or dark (the scene stays omanote's own).
                val themeMode = graph.userSettings.settings.collectAsState().value.themeMode
                com.iambishistha.omanote.ui.theme.OmanoteTheme(dark = when (themeMode) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }) {
                com.iambishistha.omanote.desktop.link.DesktopWindowContent(
                    panel,
                    app = {
                        // omanote's pane: its menus and dialogs draw inside it, over everything else in it.
                        com.iambishistha.omanote.platform.OverlayArea(overlays) {
                            OmanoteApp(graph, remember(graph) { DesktopHost(graph, updates, panel) })
                        }
                    },
                    page = { url, m -> com.iambishistha.omanote.desktop.link.LinkPanel(panel, url, ::openWithSystem, m, pinning = linkPinning) },
                )
                }
            }
        }
    }
    // Closing the window stops sync before the database closes (no background process left).
    kotlinx.coroutines.runBlocking { shutdown(graph) }
    relaunch?.let { runCatching { com.iambishistha.omanote.desktop.update.launchDetached(it) } }
}
