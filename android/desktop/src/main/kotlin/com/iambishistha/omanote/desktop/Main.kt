package com.iambishistha.omanote.desktop

import androidx.compose.ui.layout.layout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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

/**
 * Opens [uri] with the system: the default browser, the mail app. Off the window's thread: Java's
 * own launcher (gnome_url_show on Linux) waits on the browser and can hang, which froze omanote
 * after Open in browser (2026-12-22). On Linux, xdg-open first: it starts and returns.
 */
fun openWithSystem(uri: String) {
    Thread({
        val os = System.getProperty("os.name").orEmpty()
        val linux = !os.startsWith("Mac", ignoreCase = true) && !os.startsWith("Windows", ignoreCase = true)
        if (linux && runCatching { ProcessBuilder("xdg-open", uri).start() }.isSuccess) return@Thread
        runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(uri)) }
            .onFailure { if (os.startsWith("Mac", ignoreCase = true)) runCatching { ProcessBuilder("open", uri).start() } }
    }, "open-with-system").apply { isDaemon = true; start() }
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
    // Quitting doesn't close the composer, which is what keeps its text otherwise.
    graph.composerModel.persistDraft()
    graph.saveOpenEditors()
    // The window is gone by now; a slow connection holds the process for 3 seconds at most.
    kotlinx.coroutines.withTimeoutOrNull(3_000) { graph.finishSharing() }
    (graph.sync as com.iambishistha.omanote.desktop.sync.DesktopSync).closeAndWait()
    (graph.reminders as com.iambishistha.omanote.desktop.reminders.DesktopReminders).close()
    graph.stopWork()
    graph.container.db.close()
}

/** Adds what the browser's extension left in [dir]'s inbox, with each new bookmark's title and picture fetched. */
private fun inboxWatcher(graph: AppGraph, dir: File) = com.iambishistha.omanote.desktop.inbox.InboxWatcher(
    com.iambishistha.omanote.data.inbox.Inbox(dir), graph.repos, graph.container.scope,
    com.iambishistha.omanote.data.inbox.InboxActions(graph.container.db, graph.noteActions, graph.todoActions, graph.bookmarkActions)::add,
    onBookmark = { graph.linkPreviews.fillBookmark(it) },
    onUnread = { graph.toasts.show("A save from your browser couldn't be read. It's kept in omanote's inbox folder.") },
)

/** Whether this desktop can show notifications (on Linux, libnotify's notify-send is installed). */
private val canNotify: Boolean by lazy {
    com.iambishistha.omanote.desktop.reminders.notificationsAvailable(System.getProperty("os.name").orEmpty(), System.getenv("PATH").orEmpty())
}

/**
 * Compose's build-time training run (the release build's AotPrebuild): the packaged app runs
 * once and the classes it loads become the archive every launch maps. It runs on a throwaway data
 * folder holding a made-up day, so the canvas's classes are among them, starts no sync or update
 * check, and closes itself after [TRAINING_RUN_MS]. It must always end: the release build waits
 * for it, and on CI a window that can't draw (no EGL under Xvfb) used to leave it running until
 * the 6-hour job limit. So it ends with an explicit exit (main's other threads would keep the JVM
 * alive), and a watchdog ends it anyway after [TRAINING_RUN_LIMIT_MS], first printing every
 * thread's stack so the build log shows where it was stuck. The watchdog halts rather than exits:
 * a stuck window can hold up the shutdown hooks (on macOS a fatal error's dialog did, past the
 * job's limit), and the JVM writes the archive on halt too.
 */
private val trainingRun = System.getProperty("compose.aot.training-run") == "true"
private const val TRAINING_RUN_MS = 8_000L
private const val TRAINING_RUN_LIMIT_MS = 90_000L

private fun startTrainingWatchdog() = Thread({
    Thread.sleep(TRAINING_RUN_LIMIT_MS)
    System.err.println("omanote training run: still running after ${TRAINING_RUN_LIMIT_MS / 1000} s; ending it")
    // Where it's stuck, in the build log.
    for ((t, stack) in Thread.getAllStackTraces()) {
        System.err.println("omanote training run: thread \"${t.name}\" ${t.state}")
        stack.take(25).forEach { System.err.println("omanote training run:     at $it") }
    }
    Runtime.getRuntime().halt(0)
}, "training-watchdog").apply { isDaemon = true; start() }

fun main(args: Array<String>) {
    // Before anything else: started by a browser with something to save, omanote only takes that and ends.
    if (com.iambishistha.omanote.desktop.inbox.startedByBrowser(args)) com.iambishistha.omanote.desktop.inbox.helperMain()
    if (trainingRun) startTrainingWatchdog()
    // First of all: the system's C++ library before the database's (NativeLoadOrder.kt).
    com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("main")
    loadGraphicsBeforeDatabase()
    com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("native-libs")
    if (trainingRun) System.err.println("omanote training run: native-libs")
    val dir = if (trainingRun) java.nio.file.Files.createTempDirectory("omanote-training").toFile() else defaultDataDir()
    val oneCopy = OneCopy(dir)
    if (!oneCopy.claim()) {
        System.err.println("omanote is already open.")
        kotlin.system.exitProcess(0)
    }
    // Before any window: docks and switchers find omanote's icon by this class. The main window is
    // Nucleus's (its web view lives only in a Nucleus window); the file pickers are still Java's.
    nameNucleusWindows(WINDOW_CLASS)
    // Java's class is X11's alone. Only there: elsewhere asking for Java's toolkit starts it, and on
    // macOS that launches Java's own app before Nucleus's, whose window then never composes.
    if (System.getProperty("os.name").orEmpty().startsWith("Linux")) nameWindowClass(WINDOW_CLASS)
    com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("window-class")
    if (trainingRun) System.err.println("omanote training run: window-class")
    // Tiling Wayland compositors: without this the packaged app draws only part of its window.
    if (needsNonReparenting(System.getProperty("os.name").orEmpty(), System.getenv())) markNonReparenting()
    // The person's cursor theme, looked up while omanote starts and set before GTK opens the display.
    val useCursorTheme = prepareDesktopCursorTheme()
    com.iambishistha.omanote.platform.RemoteImages.cache = com.iambishistha.omanote.platform.RemoteImageCache(java.io.File(dir, "image-cache"))
    val graph = desktopGraph(dir)
    tellOfLastCrash(dir, graph.toasts)
    com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("graph")
    if (trainingRun) System.err.println("omanote training run: graph")
    // Debug only (OMANOTE_PERF=1): the performance overlay and its log; and with OMANOTE_PERF_SEED, a heavy made-up day.
    com.iambishistha.omanote.desktop.perf.PerfMonitor.start(dir)
    com.iambishistha.omanote.desktop.perf.seedForBenchmark(graph)
    if (trainingRun) com.iambishistha.omanote.desktop.perf.seedDay(graph, 30)
    // Sync runs while the window is open (spec "Sync runs").
    (graph.sync as com.iambishistha.omanote.desktop.sync.DesktopSync).onMoved = { graph.toasts.show("This omanote was copied from another computer. Pair your devices again in Settings.") }
    if (!trainingRun) { graph.sync.start(); graph.startCalendar(); graph.startSharing() }
    // What the browser's extension saved, now and while omanote is open.
    val inbox = if (trainingRun) null else inboxWatcher(graph, dir).also { it.start() }
    if (!trainingRun) com.iambishistha.omanote.desktop.inbox.signUpInstalledOmanote(dir)
    com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("sync-start")
    val scale = extraUiScale()
    // An update that installs closes omanote the normal way (below), so the database closes cleanly.
    val exitRequested = androidx.compose.runtime.mutableStateOf(false)
    val quitGuard = QuitGuard(graph::saveOpenEditors, say = { graph.toasts.show(it) })
    // A clicked reminder: its todo opens and the window comes forward.
    val openTodo = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    (graph.reminders as com.iambishistha.omanote.desktop.reminders.DesktopReminders).onOpen = { openTodo.value = it }
    // What to start after this copy has fully shut down (the updated omanote), never alongside it.
    var relaunch: List<String>? = null
    // A kill or Ctrl+C closes the window the same way, never exiting under GTK (ProcessExit.kt).
    val stopSignals = StopSignals(onStop = { exitRequested.value = true }, onForce = ::exitNow)
    stopSignals.install()
    val updates = com.iambishistha.omanote.desktop.update.desktopUpdates(graph, graph.container.scope) { command ->
        relaunch = command
        exitRequested.value = true
    }
    if (!trainingRun) updates.start()
    if (!trainingRun) Thread(::restoreJarDates, "startup-cache").apply { isDaemon = true; start() }
    com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("updates-start")
    // The page's width as last dragged, kept across links and restarts.
    val windowPrefs = graph.platform.preferences("omanote.desktop")
    val panel = com.iambishistha.omanote.desktop.link.LinkPanelState(
        share = windowPrefs.getFloat("linkPanelShare", com.iambishistha.omanote.desktop.link.PANEL_SHARE),
        onShare = { windowPrefs.edit().putFloat("linkPanelShare", it).apply() },
    )
    // Debug only: the overlay's F6 opens a local page in the link panel (no network).
    if (com.iambishistha.omanote.desktop.perf.PerfMonitor.enabled) {
        val page = File(dir, "perf-link.html").apply { writeText("<!doctype html><title>bench</title><body style='font:16px sans-serif;padding:40px'>" + "<p>Benchmark link page.</p>".repeat(40)) }
        // OMANOTE_PERF_LINK: open that address instead, to check a real site.
        val link = System.getenv("OMANOTE_PERF_LINK")?.takeIf { it.isNotBlank() } ?: page.toURI().toString()
        com.iambishistha.omanote.platform.PerfProbe.actions["open-link"] = { panel.open(link) }
        // F4 fails a frame's layout, as a real bug would, to check a crash closes the app (crashed()).
        com.iambishistha.omanote.platform.PerfProbe.actions["crash"] = { debugCrash.value = true }
    }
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
    // The link bar's pin: a bookmark pins as itself, any other page by its address.
    val linkPinning = com.iambishistha.omanote.desktop.link.LinkPinning(graph.repos.bookmarks.observeLive(), sideTabs)
    // The link bar's "Open on" a paired device.
    val elsewhere = com.iambishistha.omanote.ui.links.OpenElsewhere(graph.sync)
    // The window's own overlays (its dialogs and menus), which Escape checks before closing a link.
    val overlays = com.iambishistha.omanote.platform.OverlayStack()
    // Nucleus would end the process itself when the window closes, skipping the shutdown below; and
    // its single-instance lock would stop the updated copy that an install starts (relaunch).
    useCursorTheme()
    com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("before-window")
    if (trainingRun) System.err.println("omanote training run: before-window")
    // An error out of the window's loop (a bad frame, say) ends that loop and the main thread, but the
    // app's other threads kept the process, and its dead window, up: nothing could close it. Caught
    // here, it's kept in last-crash.txt, the database closes as on a normal quit, and the process ends.
    // Nucleus would first show its own "Fatal Error" dialog of stack trace and wait on it: on Hyprland
    // the owner never saw it, so the window just hung (2026-12-22). The error is kept here instead.
    System.setProperty("nucleus.tao.fatalErrorDialog", "false")
    val crash = runCatching {
    nucleusApplication(exitProcessOnExit = false, enableSingleInstance = false) {
        // On macOS Nucleus composes on the process's first thread, which the JVM didn't start and so
        // has no class loader; Compose loads every resource (the window's icon first) through it.
        Thread.currentThread().run { if (contextClassLoader == null) contextClassLoader = DesktopHost::class.java.classLoader }
        remember { com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("app-composing"); if (trainingRun) System.err.println("omanote training run: app-composing"); 0 }
        // Closing lets go of the link's web view first, then the window: GTK destroying the window
        // with the web view's own native window still in it can fail with an X error, on which GDK
        // ends the process before the database closes. A few frames, at most half a second.
        var quitting by remember { androidx.compose.runtime.mutableStateOf(false) }
        if (quitting) androidx.compose.runtime.LaunchedEffect(Unit) {
            kotlinx.coroutines.withTimeoutOrNull(500) { repeat(3) { androidx.compose.runtime.withFrameNanos { } } }
            exitApplication()
        }
        // On the window's own thread, not the updater's (or the signal's).
        if (exitRequested.value) androidx.compose.runtime.LaunchedEffect(Unit) { quitting = true }
        if (trainingRun) androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(TRAINING_RUN_MS); exitRequested.value = true }
        val back = remember { DesktopBackDispatcher() }
        val closing = androidx.compose.runtime.rememberCoroutineScope()
        Window(
            onCloseRequest = { closing.launch { if (quitGuard.mayClose()) quitting = true } },
            title = "omanote",
            icon = androidx.compose.ui.res.painterResource("omanote-icon.png"),
            state = rememberWindowState(size = DpSize(1100.dp * scale, 900.dp * scale)),
            // Escape is the phone's back gesture: it closes the innermost sheet, page or menu, then the open link.
            onPreviewKeyEvent = { e ->
                com.iambishistha.omanote.desktop.perf.PerfMonitor.onKey(e) ||
                (e.type == KeyEventType.KeyDown && e.key == Key.Escape && com.iambishistha.omanote.desktop.link.escape(back, panel) { com.iambishistha.omanote.platform.layerOpen(overlays) }) ||
                    (com.iambishistha.omanote.desktop.files.isPaste(e) && com.iambishistha.omanote.platform.KeyShortcuts.paste?.invoke() == true) ||
                    com.iambishistha.omanote.platform.KeyShortcuts.handler?.invoke(e) == true
            },
            onKeyEvent = { e -> com.iambishistha.omanote.platform.KeyShortcuts.fallback?.invoke(e) == true },
        ) {
            fun comeForward() {
                nucleusWindow.setMinimized(false)
                nucleusWindow.toFront()
                nucleusWindow.requestFocus()
            }
            // omanote was opened again: show this window rather than a second one.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                while (true) {
                    if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { oneCopy.asked() }) comeForward()
                    kotlinx.coroutines.delay(300)
                }
            }
            val clickedTodo by openTodo.collectAsState()
            androidx.compose.runtime.LaunchedEffect(clickedTodo) { if (clickedTodo != null) comeForward() }
            remember {
                com.iambishistha.omanote.desktop.perf.PerfMonitor.boot("window-composing")
                // In the build log: whether the archive's run reached the UI's classes.
                if (trainingRun) System.err.println("omanote training run: the window is composing")
                0
            }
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
                // The sidebar marks the link open beside omanote. Watched, not read in a SideEffect: an
                // effect's reads don't recompose, so a new link went unseen until something else did.
                androidx.compose.runtime.LaunchedEffect(panel, sideTabs) {
                    sideTabs.closeLink = panel::close
                    androidx.compose.runtime.snapshotFlow { panel.url to panel.title }.collect { (u, t) -> sideTabs.openLink = u; sideTabs.openLinkTitle = t }
                }
                // The page's bar and the line beside it in omanote's light or dark (the scene stays omanote's own).
                val themeMode = graph.userSettings.settings.collectAsState().value.themeMode
                com.iambishistha.omanote.ui.theme.OmanoteTheme(dark = when (themeMode) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }) {
                com.iambishistha.omanote.desktop.perf.PerfOverlay {
                com.iambishistha.omanote.desktop.link.DesktopWindowContent(
                    panel,
                    app = {
                        // omanote's pane: its menus and dialogs draw inside it, over everything else in it.
                        com.iambishistha.omanote.platform.OverlayArea(overlays) {
                            val host = remember(graph) { DesktopHost(graph, updates, panel) }
                            // A page sent from the phone opens as one clicked here does.
                            androidx.compose.runtime.LaunchedEffect(host) { com.iambishistha.omanote.ui.links.openLinksIn(graph.sync, graph.toasts, host.uriHandler::openUri) }
                            OmanoteApp(graph, host, clickedTodo, onOpenTodoHandled = { openTodo.value = null })
                            if (debugCrash.value) androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.layout { _, _ -> error("omanote debug crash (F4)") })
                        }
                    },
                    page = { url, m -> if (!quitting) com.iambishistha.omanote.desktop.link.LinkPanel(panel, url, ::openWithSystem, m, pinning = linkPinning, elsewhere = elsewhere) },
                )
                }
                }
            }
        }
    }
    }.exceptionOrNull()
    if (crash != null) crashed(crash, dir)
    // Closing the window stops sync before the database closes (no background process left).
    // The app's scopes run on the window's thread, and stopping them waits for their last steps
    // there. On macOS that loop never runs again once the window is gone (nor does Nucleus fall
    // back), so the wait never ended: those steps run here instead, through the dispatcher's own
    // drain (internal to Nucleus, so looked up; without it, shutdown waits as it always did).
    val drainWindowThread = runCatching {
        val dispatcher = Class.forName("dev.nucleusframework.window.tao.dispatch.TaoMainDispatcher")
        val drain = dispatcher.getMethod("drain")
        val instance = dispatcher.getField("INSTANCE").get(null)
        ({ drain.invoke(instance); Unit })
    }.getOrNull()
    kotlinx.coroutines.runBlocking {
        val leftovers = drainWindowThread?.let { drainNow ->
            launch(kotlinx.coroutines.Dispatchers.Default) { while (true) { runCatching { drainNow() }; kotlinx.coroutines.delay(5) } }
        }
        inbox?.closeAndWait()
        shutdown(graph)
        leftovers?.cancel()
    }
    oneCopy.release()
    if (trainingRun) dir.deleteRecursively()
    relaunch?.let { runCatching { com.iambishistha.omanote.desktop.update.launchDetached(it) } }
    // Closed by a signal: report it, as the JVM would have (ProcessExit.kt).
    if (stopSignals.exitCode != 0) kotlin.system.exitProcess(stopSignals.exitCode)
    // The training run ends here whatever else still runs (TRAINING_RUN_LIMIT_MS's note).
    if (trainingRun) kotlin.system.exitProcess(0)
    // After a crash, out without waiting on the window's threads or the shutdown hooks.
    if (crash != null) Runtime.getRuntime().halt(1)
}

/**
 * The start after a crash says so once: the window had simply vanished. The report stays in the
 * data folder, renamed so it's told only once, and the toast opens it.
 */
internal fun tellOfLastCrash(dir: java.io.File, toasts: com.iambishistha.omanote.ui.shell.ToastQueue, open: (String) -> Unit = ::openWithSystem) {
    val crash = java.io.File(dir, "last-crash.txt").takeIf { it.isFile } ?: return
    val seen = java.io.File(dir, "last-crash-seen.txt")
    seen.delete()
    if (!crash.renameTo(seen)) return
    toasts.show("omanote closed after an error.", actionLabel = "See report") { open(seen.toURI().toString()) }
}

/** Debug only (OMANOTE_PERF=1, F4): a frame whose layout fails. */
private val debugCrash = androidx.compose.runtime.mutableStateOf(false)

/** How long a crashed app may take to close its database before it's ended regardless. */
private const val CRASH_SHUTDOWN_MS = 5_000L

/**
 * An error ended the window's loop: says so on stderr and in [dir]'s last-crash.txt (the app's
 * stack, for a bug report), and makes sure the process ends even if closing the database hangs.
 */
private fun crashed(error: Throwable, dir: java.io.File) {
    System.err.println("omanote: the window stopped on an error; closing")
    error.printStackTrace()
    runCatching {
        java.io.File(dir, "last-crash.txt").writeText("${java.time.Instant.now()}\n${error.stackTraceToString()}")
    }
    Thread({
        Thread.sleep(CRASH_SHUTDOWN_MS)
        System.err.println("omanote: still closing after ${CRASH_SHUTDOWN_MS / 1000} s; ending it")
        Runtime.getRuntime().halt(1)
    }, "crash-watchdog").apply { isDaemon = true; start() }
}
