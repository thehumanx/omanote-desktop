package com.iambishistha.omanote.desktop.reminders

import com.iambishistha.omanote.domain.Todo
import dev.nucleusframework.notification.AuthorizationOption
import dev.nucleusframework.notification.AuthorizationStatus
import dev.nucleusframework.notification.DeliveredNotification
import dev.nucleusframework.notification.NotificationAction
import dev.nucleusframework.notification.NotificationCategory
import dev.nucleusframework.notification.NotificationCenter
import dev.nucleusframework.notification.NotificationCenterDelegate
import dev.nucleusframework.notification.NotificationContent
import dev.nucleusframework.notification.NotificationRequest
import dev.nucleusframework.notification.NotificationResponse
import dev.nucleusframework.notification.NotificationSound
import dev.nucleusframework.notification.PresentationOption
import dev.nucleusframework.notification.windows.DismissalReason
import dev.nucleusframework.notification.windows.ShortcutPolicy
import dev.nucleusframework.notification.windows.ToastContent
import dev.nucleusframework.notification.windows.ToastNotificationListener
import dev.nucleusframework.notification.windows.ToastScenario
import dev.nucleusframework.notification.windows.WindowsNotificationCenter
import dev.nucleusframework.notification.windows.toast
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/*
 * Reminders with Done and Snooze on Windows and macOS, through Nucleus's notification modules. The
 * plain ones they replace (DesktopReminders.kt) stay as the fallback: a reminder that can't show with
 * buttons still shows.
 */

/** Whether the system will show notifications with buttons: DECLINED is the person's own answer, so nothing is shown another way. */
internal enum class CentreState { READY, DECLINED, UNAVAILABLE }

/** A system's own notifications, as far as a reminder needs them. Called off the UI thread. */
internal interface NotificationCentre {
    /** May wait for the person to answer the system's question. */
    fun state(): CentreState

    /** Shows [id], replacing one of the same id. [snooze] is the button's label, or null for no such button. */
    fun post(id: String, title: String, body: String, snooze: String?)

    /** Where the buttons, a click and a failure to show are reported, by id. Set once, before the first [post]. */
    fun listen(answered: (id: String, ReminderAnswer?) -> Unit, failed: (id: String) -> Unit)

    /** omanote is closing: takes [ids] off the screen before it goes. */
    fun remove(ids: Collection<String>)
}

/** Reminders in [centre], or through [plain] when it can't show them. */
internal class CentreNotifier(private val centre: NotificationCentre, private val plain: ReminderNotifier) : ReminderNotifier {
    private class Waiting(val onAnswer: (ReminderAnswer?) -> Unit, val showPlain: () -> Unit)

    private val waiting = ConcurrentHashMap<String, Waiting>()
    private val listening = lazy { centre.listen({ id, answer -> waiting.remove(id)?.onAnswer?.invoke(answer) }, { id -> waiting.remove(id)?.showPlain?.invoke() }) }

    override fun show(title: String, todo: Todo, snoozeMinutes: Int, onAnswer: (ReminderAnswer?) -> Unit) {
        val showPlain = { plain.show(title, todo, snoozeMinutes, onAnswer) }
        Thread {
            when (runCatching { centre.state() }.getOrDefault(CentreState.UNAVAILABLE)) {
                CentreState.DECLINED -> onAnswer(null)
                CentreState.UNAVAILABLE -> showPlain()
                CentreState.READY -> {
                    // Short: Windows allows an id of 16 letters.
                    val id = "%08x".format(todo.id.hashCode())
                    waiting[id] = Waiting(onAnswer, showPlain)
                    runCatching {
                        listening.value
                        centre.post(id, title, todo.title, if (canSnooze(todo)) "Snooze ${snoozeMinutes}m" else null)
                    }.onFailure { waiting.remove(id)?.showPlain?.invoke() }
                }
            }
        }.apply { isDaemon = true; start() }
    }

    /** Takes back the ones not answered: once omanote has closed, nothing hears their buttons. */
    override fun close() {
        val ids = waiting.keys.toList()
        waiting.clear()
        if (ids.isNotEmpty()) runCatching { centre.remove(ids) }
    }
}

/**
 * Windows toasts. Windows shows them only for a program with a Start menu shortcut that names it, so
 * the installer's own one is given the name. Without that shortcut (a copy run from a folder, or the
 * shortcut deleted) the plain notification is used: the module would otherwise add a second omanote.
 */
internal object WindowsToasts : NotificationCentre {
    private const val NAME = "com.omanote.desktop"
    private const val GROUP = "reminders"

    /** The installer's shortcut from the Programs folder (menuGroup and packageName in build.gradle.kts), without ".lnk". */
    private const val SHORTCUT = "omanote\\omanote"

    /** Windows takes a moment to learn a shortcut's new name, and drops toasts until it has. */
    private const val NEW_NAME_WAIT_MS = 3_000L

    private var ready = false

    internal fun shortcut(appData: String?): File? =
        appData?.takeIf { it.isNotBlank() }?.let { File(it, "Microsoft/Windows/Start Menu/Programs/omanote/omanote.lnk") }

    @Synchronized override fun state(): CentreState {
        if (ready) return CentreState.READY
        val shortcut = shortcut(System.getenv("APPDATA"))?.takeIf { it.isFile } ?: return CentreState.UNAVAILABLE
        val before = shortcut.lastModified()
        if (!WindowsNotificationCenter.initialize(NAME, SHORTCUT, ShortcutPolicy.REQUIRE_CREATE)) return CentreState.UNAVAILABLE
        if (shortcut.lastModified() != before) Thread.sleep(NEW_NAME_WAIT_MS)
        ready = true
        return CentreState.READY
    }

    private var failed: (String) -> Unit = {}

    override fun post(id: String, title: String, body: String, snooze: String?) =
        WindowsNotificationCenter.show(reminderToast(title, body, snooze), tag = id, group = GROUP) { error -> if (error != null) failed(id) }

    override fun listen(answered: (id: String, ReminderAnswer?) -> Unit, failed: (id: String) -> Unit) {
        this.failed = failed
        WindowsNotificationCenter.addListener(object : ToastNotificationListener {
            override fun onActivated(tag: String, group: String, arguments: String, userInputs: Map<String, String>) = answered(tag, answerFor(arguments))
            override fun onDismissed(tag: String, group: String, reason: DismissalReason) = answered(tag, null)
            override fun onFailed(tag: String, group: String, errorCode: Int) = failed(tag)
        })
    }

    /** The module removes on a thread of its own, which would end with the app: its shutdown waits for that thread, and this for a second at most. */
    override fun remove(ids: Collection<String>) = Thread {
        ids.forEach { WindowsNotificationCenter.remove(it, GROUP) }
        WindowsNotificationCenter.uninitialize()
    }.run { isDaemon = true; start(); join(1_000) }
}

/** Stays on screen until it's answered: the module stops hearing one that has slid away. */
internal fun reminderToast(title: String, body: String, snooze: String?): ToastContent = toast {
    launch = OPEN
    scenario = ToastScenario.REMINDER
    visual {
        text(title)
        text(body)
    }
    actions {
        button("Done", arguments = DONE)
        if (snooze != null) button(snooze, arguments = SNOOZE)
    }
}

/** Notification Center. The first reminder is when macOS asks whether omanote may notify. */
internal object MacNotifications : NotificationCentre {
    private const val ASK_WAIT_S = 10L

    /** Every kind shown so far: macOS replaces the whole set, and one still on screen keeps its buttons only while its kind is in it. */
    private val kinds = mutableMapOf<String, NotificationCategory>()

    override fun state(): CentreState {
        if (!NotificationCenter.isAvailable) return CentreState.UNAVAILABLE
        val answer = CompletableFuture<Pair<Boolean, String?>>()
        NotificationCenter.requestAuthorization(setOf(AuthorizationOption.ALERT, AuthorizationOption.SOUND)) { granted, error -> answer.complete(granted to error) }
        // Not answered yet: this reminder shows the plain way, and the next one asks again.
        val (granted, error) = runCatching { answer.get(ASK_WAIT_S, TimeUnit.SECONDS) }.getOrNull() ?: return CentreState.UNAVAILABLE
        return stateFor(granted, error) {
            val status = CompletableFuture<AuthorizationStatus>()
            NotificationCenter.getNotificationSettings { status.complete(it.authorizationStatus) }
            runCatching { status.get(ASK_WAIT_S, TimeUnit.SECONDS) }.getOrNull()
        }
    }

    /** macOS gives the same error for "turned off in System Settings" and "this app can't notify": only the first is an answer. */
    internal fun stateFor(granted: Boolean, error: String?, status: () -> AuthorizationStatus?): CentreState = when {
        granted -> CentreState.READY
        error == null || status() == AuthorizationStatus.DENIED -> CentreState.DECLINED
        else -> CentreState.UNAVAILABLE
    }

    private var failed: (String) -> Unit = {}

    override fun post(id: String, title: String, body: String, snooze: String?) {
        val kind = kindFor(snooze)
        synchronized(kinds) {
            if (kinds.put(kind.identifier, kind) == null) NotificationCenter.setNotificationCategories(kinds.values.toSet())
        }
        NotificationCenter.add(
            NotificationRequest(id, NotificationContent(title = title, body = body, sound = NotificationSound.Default, categoryIdentifier = kind.identifier)),
        ) { error -> if (error != null) failed(id) }
    }

    internal fun kindFor(snooze: String?) = NotificationCategory(
        identifier = snooze ?: "repeating",
        actions = listOfNotNull(NotificationAction(DONE, "Done"), snooze?.let { NotificationAction(SNOOZE, it) }),
    )

    override fun listen(answered: (id: String, ReminderAnswer?) -> Unit, failed: (id: String) -> Unit) {
        this.failed = failed
        NotificationCenter.setDelegate(object : NotificationCenterDelegate {
            // Shown while omanote is in front too.
            override fun willPresent(notification: DeliveredNotification) = setOf(PresentationOption.BANNER, PresentationOption.LIST, PresentationOption.SOUND)
            override fun didReceive(response: NotificationResponse) = answered(response.notification.identifier, answerFor(response.actionIdentifier))
        })
    }

    override fun remove(ids: Collection<String>) = NotificationCenter.removeDeliveredNotifications(ids.toList())
}

private const val OPEN = "open"
private const val DONE = "done"
private const val SNOOZE = "snooze"

/** What a button's name, or a click on the notification itself, answers. */
internal fun answerFor(action: String): ReminderAnswer? = when (action) {
    DONE -> ReminderAnswer.DONE
    SNOOZE -> ReminderAnswer.SNOOZE
    OPEN, NotificationAction.DEFAULT_ACTION_IDENTIFIER -> ReminderAnswer.OPEN
    else -> null
}
