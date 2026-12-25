package com.iambishistha.omanote.desktop.reminders

import com.iambishistha.omanote.AppReminders
import com.iambishistha.omanote.data.calendar.zoneOf
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.LATE_REMINDER_SYNC_WAIT_MS
import com.iambishistha.omanote.domain.ReminderFire
import com.iambishistha.omanote.domain.ReminderPrefs
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.nextReminderFire
import com.iambishistha.omanote.domain.reminderTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** What a reminder notification can be answered with (the phone's Done, Snooze and Dismiss), or a click on it. */
enum class ReminderAnswer { DONE, SNOOZE, DISMISS, OPEN }

/** Shows a reminder and reports the button pressed (null: closed or timed out). */
fun interface ReminderNotifier {
    fun show(title: String, todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit)

    /** omanote is closing. */
    fun close() {}
}

/** A repeating reminder has no Snooze, as on the phone: that would move it off its schedule. */
internal fun canSnooze(todo: Todo) = todo.recurrence == null && todo.reminderEveryMinutes == null

/**
 * Reminders on the desktop: the phone's planner ([nextReminderFire]) and rules, with a timer per
 * todo while the app is open instead of Android's alarms. A reminder that came due while the app
 * was closed fires when it opens, saying when it was for.
 */
class DesktopReminders(
    private val db: OmanoteDb,
    private val prefs: () -> ReminderPrefs,
    private val clock: Clock,
    private val notifier: ReminderNotifier,
) : AppReminders {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val timers = ConcurrentHashMap<String, Job>()

    /** The reminder last shown for each todo: two timers for one, booked at the same moment, show it once. */
    private val shown = ConcurrentHashMap<String, String>()

    /** Set once the graph exists: the actions a fired or answered reminder runs (they book the next one). */
    lateinit var todoActions: TodoActions

    /** A reminder was clicked: shows its todo. Set by the window. */
    @Volatile var onOpen: (todoId: String) -> Unit = {}

    override suspend fun sync(todoIds: Collection<String>) {
        for (id in todoIds) {
            timers.remove(id)?.cancel()
            val todo = db.todos().get(id)?.row ?: continue
            val fire = nextReminderFire(todo, clock.now(), db.zoneOf(id, clock.zone), prefs().leadMinutes) ?: continue
            timers.put(id, scope.launch {
                if (fire.isLate(clock.now()) && db.sync().peers().isNotEmpty()) delay(LATE_REMINDER_SYNC_WAIT_MS)
                wait(fire)
                fire(id, fire)
            })?.cancel()
        }
    }

    override suspend fun rescheduleAll() = sync(db.todos().openWithDueTime().map { it.row.id })

    /** Waits in short steps against the clock, so a suspend or a clock change can't make it fire late or early by much. */
    private suspend fun wait(fire: ReminderFire) {
        while (true) {
            val left = fire.atMillis - clock.now()
            if (left <= 0) return
            delay(minOf(left, 30_000))
        }
    }

    private suspend fun fire(todoId: String, planned: ReminderFire) {
        val todo = db.todos().get(todoId)?.row ?: return
        val zone = db.zoneOf(todoId, clock.zone)
        val due = nextReminderFire(todo, clock.now(), zone, prefs().leadMinutes)
        // Changed since it was booked (done, moved, deleted): book whatever is due now instead.
        if (due == null || due.slotKey != planned.slotKey || due.atMillis > clock.now()) {
            sync(listOf(todoId))
            return
        }
        if (shown.put(todoId, due.slotKey) == due.slotKey) return
        val snooze = prefs().snoozeMinutes
        notifier.show(reminderTitle(due, todo, clock.now(), zone), todo, snooze) { answer -> scope.launch { answer(todoId, due.occurrenceDateKey, answer, snooze) } }
        todoActions.markFired(todoId)
    }

    private suspend fun answer(todoId: String, occurrence: String, answer: ReminderAnswer?, snoozeMinutes: Int) {
        val todo = todoActions.todo(todoId) ?: return
        when (answer) {
            ReminderAnswer.DONE -> when {
                todo.recurrence != null -> todoActions.completeOccurrence(todoId, occurrence)
                todo.status == "open" -> todoActions.toggle(todoId)
            }
            ReminderAnswer.SNOOZE -> todoActions.snooze(todoId, snoozeMinutes)
            ReminderAnswer.DISMISS -> todoActions.dismiss(todoId)
            ReminderAnswer.OPEN -> onOpen(todoId)
            null -> Unit
        }
    }

    /** Stops every timer and waits for any reminder in progress. */
    suspend fun close() {
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin()
        notifier.close()
    }
}

/**
 * Linux's desktop notifications (`notify-send`, libnotify): the reminder with Done and Snooze
 * buttons, like the phone's. Without notify-send nothing shows, and the reminder still counts as fired.
 */
object LinuxNotifier : ReminderNotifier {
    override fun show(title: String, todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit) {
        Thread {
            val answer = runCatching {
                val p = ProcessBuilder(notifySendCommand(title, todo, snoozeMinutes)).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText().trim()
                p.waitFor()
                when (out.lines().lastOrNull()?.trim()) {
                    "done" -> ReminderAnswer.DONE
                    "snooze" -> ReminderAnswer.SNOOZE
                    "default" -> ReminderAnswer.OPEN
                    else -> null
                }
            }.getOrNull()
            onAnswer(answer)
        }.apply { isDaemon = true; name = "omanote-reminder" }.start()
    }
}

/** The `notify-send` call for a reminder: a click opens it. */
internal fun notifySendCommand(title: String, todo: Todo, snoozeMinutes: Int): List<String> = buildList {
    addAll(listOf("notify-send", "--app-name=omanote", "--urgency=normal", "--wait", "--action=default=Open", "--action=done=Done"))
    if (canSnooze(todo)) add("--action=snooze=Snooze ${snoozeMinutes}m")
    addAll(listOf("--", title, todo.title))
}

internal val WindowsNotifier: ReminderNotifier = CentreNotifier(WindowsToasts, plain = TrayNotifier)
internal val MacNotifier: ReminderNotifier = CentreNotifier(MacNotifications, plain = BannerNotifier)

/** The notifier for this system: libnotify on Linux, toasts on Windows, Notification Center on a Mac. */
fun notifierFor(osName: String): ReminderNotifier = when {
    osName.startsWith("Windows", ignoreCase = true) -> WindowsNotifier
    osName.startsWith("Mac", ignoreCase = true) -> MacNotifier
    else -> LinuxNotifier
}

/** Whether reminders can show here: Linux needs notify-send on the PATH; Windows and macOS always can. */
fun notificationsAvailable(osName: String, path: String): Boolean =
    if (osName.startsWith("Windows", ignoreCase = true) || osName.startsWith("Mac", ignoreCase = true)) true
    else path.split(java.io.File.pathSeparatorChar).any { java.io.File(it, "notify-send").canExecute() }

/**
 * Windows without toasts: a notification from omanote's tray icon (Java's SystemTray), added the
 * first time one is needed. A click on it opens the todo. It has no Done or Snooze buttons.
 */
object TrayNotifier : ReminderNotifier {
    /** Answers the reminder last shown, once: the tray says a balloon was clicked, not which. */
    private val lastShown = java.util.concurrent.atomic.AtomicReference<(ReminderAnswer?) -> Unit>()

    private val icon: java.awt.TrayIcon? by lazy {
        runCatching {
            if (!java.awt.SystemTray.isSupported()) return@runCatching null
            val image = javax.imageio.ImageIO.read(TrayNotifier::class.java.getResource("/omanote-icon.png"))
            java.awt.TrayIcon(image, "omanote").apply { isImageAutoSize = true; addActionListener { clicked() } }.also { java.awt.SystemTray.getSystemTray().add(it) }
        }.getOrNull()
    }

    override fun show(title: String, todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit) {
        lastShown.set(onAnswer)
        runCatching { icon?.displayMessage(title, todo.title, java.awt.TrayIcon.MessageType.NONE) }
    }

    internal fun clicked() { lastShown.getAndSet(null)?.invoke(ReminderAnswer.OPEN) }
}

/** macOS when omanote can't notify itself: a banner through `osascript`. No buttons; the reminder counts as fired. */
object BannerNotifier : ReminderNotifier {
    override fun show(title: String, todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit) {
        runCatching { ProcessBuilder(osascriptCommand(title, todo.title)).redirectErrorStream(true).start() }
        onAnswer(null)
    }
}

/** The `osascript` call for a banner, with [title] and [body] escaped for AppleScript's string literals. */
fun osascriptCommand(title: String, body: String): List<String> {
    fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    return listOf("osascript", "-e", "display notification ${quote(body)} with title ${quote(title)}")
}
