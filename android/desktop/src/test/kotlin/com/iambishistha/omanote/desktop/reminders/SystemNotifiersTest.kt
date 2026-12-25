package com.iambishistha.omanote.desktop.reminders

import com.iambishistha.omanote.domain.Todo
import dev.nucleusframework.notification.AuthorizationStatus
import dev.nucleusframework.notification.NotificationAction
import dev.nucleusframework.notification.windows.ToastScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Reminders with buttons on Windows and macOS, and the plain ones when those can't show. The systems' own part needs a real computer. */
class SystemNotifiersTest {
    private data class Posted(val id: String, val title: String, val body: String, val snooze: String?)

    private class FakeCentre(val state: () -> CentreState) : NotificationCentre {
        val posted = LinkedBlockingQueue<Posted>()
        val removed = mutableListOf<String>()
        var refuses = false
        lateinit var answered: (String, ReminderAnswer?) -> Unit
        lateinit var failed: (String) -> Unit
        override fun state() = state.invoke()
        override fun post(id: String, title: String, body: String, snooze: String?) { if (refuses) error("no"); posted.put(Posted(id, title, body, snooze)) }
        override fun listen(answered: (id: String, ReminderAnswer?) -> Unit, failed: (id: String) -> Unit) { this.answered = answered; this.failed = failed }
        override fun remove(ids: Collection<String>) { removed += ids }
    }

    private val plain = LinkedBlockingQueue<String>()
    private val answers = LinkedBlockingQueue<String>()
    private fun notifier(centre: NotificationCentre) = CentreNotifier(centre) { _, todo, _, _ -> plain.put(todo.title) }
    private fun ReminderNotifier.remind(todo: Todo) = show("Reminder", todo, 10) { answers.put("${todo.title}: $it") }
    private fun <T : Any> LinkedBlockingQueue<T>.next(): T = checkNotNull(poll(5, TimeUnit.SECONDS)) { "nothing came" }
    private val call = Todo(id = "a-todo-with-a-long-id-0123456789", title = "Call", createdDateKey = "2026-11-07")
    private val water = call.copy(id = "t2", title = "Water", reminderEveryMinutes = 60)

    @Test fun eachReminderGetsItsOwnAnswerOnce() {
        val centre = FakeCentre { CentreState.READY }
        val notifier = notifier(centre)
        notifier.remind(call)
        val first = centre.posted.next()
        notifier.remind(water)
        val second = centre.posted.next()
        assertEquals(Posted(first.id, "Reminder", "Call", "Snooze 10m"), first)
        assertNull(second.snooze)
        assertTrue(first.id.length <= 16)
        centre.answered(second.id, ReminderAnswer.DONE)
        centre.answered(first.id, ReminderAnswer.SNOOZE)
        centre.answered(first.id, ReminderAnswer.DONE)
        assertEquals(listOf("Water: DONE", "Call: SNOOZE"), listOf(answers.next(), answers.next()))
        assertTrue(answers.isEmpty() && plain.isEmpty())
    }

    @Test fun oneThatCannotShowWithButtonsStillShows() {
        notifier(FakeCentre { CentreState.UNAVAILABLE }).remind(call)
        assertEquals("Call", plain.next())
        notifier(FakeCentre { error("a bug") }).remind(call)
        assertEquals("Call", plain.next())
        notifier(FakeCentre { CentreState.READY }.also { it.refuses = true }).remind(call)
        assertEquals("Call", plain.next())
        val later = FakeCentre { CentreState.READY }
        notifier(later).remind(call)
        val id = later.posted.next().id
        later.failed(id)
        later.failed(id)
        assertEquals("Call", plain.next())
        assertTrue(plain.isEmpty())
    }

    @Test fun someoneWhoSaidNoIsntRemindedAnotherWay() {
        notifier(FakeCentre { CentreState.DECLINED }).remind(call)
        assertEquals("Call: null", answers.next())
        assertTrue(plain.isEmpty())
    }

    @Test fun closingTakesBackTheUnanswered() {
        val centre = FakeCentre { CentreState.READY }
        val notifier = notifier(centre)
        notifier.remind(call)
        val answeredId = centre.posted.next().id
        notifier.remind(water)
        val open = centre.posted.next().id
        centre.answered(answeredId, ReminderAnswer.OPEN)
        notifier.close()
        assertEquals(listOf(open), centre.removed)
    }

    @Test fun onAMacOnlyTheirOwnNoIsANo() {
        val notCalled = { error("not asked") }
        assertEquals(CentreState.READY, MacNotifications.stateFor(true, null, notCalled))
        assertEquals(CentreState.DECLINED, MacNotifications.stateFor(false, null, notCalled))
        assertEquals(CentreState.DECLINED, MacNotifications.stateFor(false, "not allowed") { AuthorizationStatus.DENIED })
        assertEquals(CentreState.UNAVAILABLE, MacNotifications.stateFor(false, "not allowed") { AuthorizationStatus.NOT_DETERMINED })
        assertEquals(CentreState.UNAVAILABLE, MacNotifications.stateFor(false, "not allowed") { null })
    }

    @Test fun theButtonsAndAClickMeanWhatTheySay() {
        val once = MacNotifications.kindFor("Snooze 10m").actions
        assertEquals(listOf("Done" to ReminderAnswer.DONE, "Snooze 10m" to ReminderAnswer.SNOOZE), once.map { it.title to answerFor(it.identifier) })
        assertEquals(listOf("Done"), MacNotifications.kindFor(null).actions.map { it.title })
        assertEquals(ReminderAnswer.OPEN, answerFor(NotificationAction.DEFAULT_ACTION_IDENTIFIER))
        assertNull(answerFor(NotificationAction.DISMISS_ACTION_IDENTIFIER))

        val toast = reminderToast("Reminder", "Call", "Snooze 10m")
        assertEquals(ReminderAnswer.OPEN, answerFor(toast.launch))
        assertEquals(ToastScenario.REMINDER, toast.scenario)
        assertEquals(listOf("Done" to ReminderAnswer.DONE, "Snooze 10m" to ReminderAnswer.SNOOZE), toast.actions!!.buttons.map { it.content to answerFor(it.arguments) })
        assertEquals(1, reminderToast("Reminder", "Call", null).actions!!.buttons.size)
    }

    /** The installer's shortcut is found by where build.gradle.kts puts it: moving it there would quietly lose the buttons. */
    @Test fun theShortcutIsTheInstallers() {
        assertEquals("Programs/omanote/omanote.lnk", WindowsToasts.shortcut("/data")!!.path.replace('\\', '/').substringAfter("Start Menu/"))
        assertNull(WindowsToasts.shortcut(""))
        val build = listOf("build.gradle.kts", "desktop/build.gradle.kts").map { java.io.File(it).readTextOrNull() }.firstNotNullOf { it?.takeIf { t -> "upgradeUuid" in t } }
        val windows = build.substringAfter("windows {").substringBefore("macOS {")
        assertTrue("menuGroup = \"omanote\"" in windows && "packageName = \"omanote\"" in build)
    }
}
private fun java.io.File.readTextOrNull() = if (isFile) readText() else null
