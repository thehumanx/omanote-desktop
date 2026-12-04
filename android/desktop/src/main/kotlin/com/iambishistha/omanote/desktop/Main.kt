package com.iambishistha.omanote.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.AppHost
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.platform.DesktopBackDispatcher
import com.iambishistha.omanote.platform.LocalDesktopBack
import com.iambishistha.omanote.ui.settings.ReminderStatus
import java.io.File
import kotlinx.coroutines.launch

/** The desktop's side of the app's root: links open in the browser; reminders are desktop notifications. */
class DesktopHost(private val graph: AppGraph, private val updates: com.iambishistha.omanote.ui.update.UpdatesHost? = null) : AppHost {
    override val uriHandler = object : UriHandler {
        override fun openUri(uri: String) {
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
    // Before any window: docks and switchers find omanote's icon by this class.
    nameWindowClass(WINDOW_CLASS)
    val dir = defaultDataDir()
    val graph = desktopGraph(dir)
    // Sync runs while the window is open (spec "Sync runs").
    graph.sync.start()
    val scale = extraUiScale()
    // An update that installs closes omanote the normal way (below), so the database closes cleanly.
    var exitNow: () -> Unit = {}
    // What to start after this copy has fully shut down (the updated omanote), never alongside it.
    var relaunch: List<String>? = null
    val updates = com.iambishistha.omanote.desktop.update.desktopUpdates(graph, graph.container.scope) { command ->
        relaunch = command
        javax.swing.SwingUtilities.invokeLater { exitNow() }
    }
    updates.start()
    application {
        exitNow = ::exitApplication
        val back = remember { DesktopBackDispatcher() }
        Window(
            onCloseRequest = ::exitApplication,
            title = "omanote",
            icon = androidx.compose.ui.res.painterResource("omanote-icon.png"),
            state = rememberWindowState(size = DpSize(1100.dp * scale, 900.dp * scale)),
            // Escape is the phone's back gesture: it closes the innermost sheet, page or menu.
            onPreviewKeyEvent = { e ->
                (e.type == KeyEventType.KeyDown && e.key == Key.Escape && back.back()) ||
                    com.iambishistha.omanote.platform.KeyShortcuts.handler?.invoke(e) == true
            },
        ) {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * scale, density.fontScale),
                LocalDesktopBack provides back,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
            ) {
                TouchDragToScroll(window) {
                    OmanoteApp(graph, remember(graph) { DesktopHost(graph, updates) })
                    // Menus draw here, over everything, wherever they were opened from.
                    com.iambishistha.omanote.platform.MenuHost()
                }
            }
        }
    }
    // Closing the window stops sync before the database closes (no background process left).
    kotlinx.coroutines.runBlocking { shutdown(graph) }
    relaunch?.let { runCatching { com.iambishistha.omanote.desktop.update.launchDetached(it) } }
}
