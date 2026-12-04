package com.iambishistha.omanote.desktop.reminders

import com.iambishistha.omanote.AppReminders
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.ReminderFire
import com.iambishistha.omanote.domain.ReminderPrefs
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.nextReminderFire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** What a reminder notification can be answered with (the phone's Done, Snooze and Dismiss). */
enum class ReminderAnswer { DONE, SNOOZE, DISMISS }

/** Shows a reminder and reports the button pressed (null: closed or timed out). */
fun interface ReminderNotifier {
    fun show(todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit)
}

/**
 * Reminders on the desktop: the phone's planner ([nextReminderFire]) and rules, with a timer per
 * todo while the app is open instead of Android's alarms. A reminder that came due while the app
 * was closed fires when it opens, unless it's older than the planner's stale limit (as on the phone).
 */
class DesktopReminders(
    private val db: OmanoteDb,
    private val prefs: () -> ReminderPrefs,
    private val clock: Clock,
    private val notifier: ReminderNotifier,
) : AppReminders {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val timers = ConcurrentHashMap<String, Job>()

    /** Set once the graph exists: the actions a fired or answered reminder runs (they book the next one). */
    lateinit var todoActions: TodoActions

    override suspend fun sync(todoIds: Collection<String>) {
        for (id in todoIds) {
            timers.remove(id)?.cancel()
            val todo = db.todos().get(id)?.row ?: continue
            val fire = nextReminderFire(todo, clock.now(), clock.zone, prefs().leadMinutes) ?: continue
            timers[id] = scope.launch { wait(fire); fire(id, fire) }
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
        val due = nextReminderFire(todo, clock.now(), clock.zone, prefs().leadMinutes)
        // Changed since it was booked (done, moved, deleted): book whatever is due now instead.
        if (due == null || due.slotKey != planned.slotKey || due.atMillis > clock.now()) {
            sync(listOf(todoId))
            return
        }
        val snooze = prefs().snoozeMinutes
        notifier.show(todo, snooze) { answer -> scope.launch { answer(todoId, due.occurrenceDateKey, answer, snooze) } }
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
            null -> Unit
        }
    }

    /** Stops every timer and waits for any reminder in progress. */
    suspend fun close() = scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin()
}

/**
 * Linux's desktop notifications (`notify-send`, libnotify): the reminder with Done and Snooze
 * buttons, like the phone's. Without notify-send nothing shows, and the reminder still counts as fired.
 */
object LinuxNotifier : ReminderNotifier {
    override fun show(todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit) {
        Thread {
            val answer = runCatching {
                val p = ProcessBuilder(
                    "notify-send", "--app-name=omanote", "--urgency=normal", "--wait",
                    "--action=done=Done", "--action=snooze=Snooze ${snoozeMinutes}m",
                    "Reminder", todo.title,
                ).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText().trim()
                p.waitFor()
                when (out.lines().lastOrNull()?.trim()) {
                    "done" -> ReminderAnswer.DONE
                    "snooze" -> ReminderAnswer.SNOOZE
                    else -> null
                }
            }.getOrNull()
            onAnswer(answer)
        }.apply { isDaemon = true; name = "omanote-reminder" }.start()
    }
}

/** The notifier for this system: libnotify on Linux, the tray on Windows, Notification Center on a Mac. */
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
 * Windows: a notification from omanote's tray icon (Java's SystemTray), added the first time one
 * is needed. It has no Done or Snooze buttons; the reminder counts as fired, as on Linux without them.
 */
object WindowsNotifier : ReminderNotifier {
    private val icon: java.awt.TrayIcon? by lazy {
        runCatching {
            if (!java.awt.SystemTray.isSupported()) return@runCatching null
            val image = javax.imageio.ImageIO.read(WindowsNotifier::class.java.getResource("/omanote-icon.png"))
            java.awt.TrayIcon(image, "omanote").apply { isImageAutoSize = true }.also { java.awt.SystemTray.getSystemTray().add(it) }
        }.getOrNull()
    }

    override fun show(todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit) {
        runCatching { icon?.displayMessage("Reminder", todo.title, java.awt.TrayIcon.MessageType.NONE) }
        onAnswer(null)
    }
}

/** macOS: a Notification Center banner through `osascript`. No buttons; the reminder counts as fired. */
object MacNotifier : ReminderNotifier {
    override fun show(todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit) {
        runCatching { ProcessBuilder(osascriptCommand("Reminder", todo.title)).redirectErrorStream(true).start() }
        onAnswer(null)
    }
}

/** The `osascript` call for a banner, with [title] and [body] escaped for AppleScript's string literals. */
fun osascriptCommand(title: String, body: String): List<String> {
    fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    return listOf("osascript", "-e", "display notification ${quote(body)} with title ${quote(title)}")
}
