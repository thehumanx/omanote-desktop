package com.iambishistha.omanote.desktop.reminders

import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.desktop.shutdown
import com.iambishistha.omanote.domain.FixedClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneId

/** Reminders on the desktop fire, show, and answer as the phone's do. */
class DesktopRemindersTest {
    private val zone = ZoneId.of("Asia/Kathmandu")
    private val clock = FixedClock(LocalDateTime.parse("2026-11-07T16:00").atZone(zone).toInstant().toEpochMilli(), zone)

    @Test fun aDueReminderShowsAndDoneTicksIt() = runBlocking {
        val shown = mutableListOf<String>()
        var answer: ((ReminderAnswer?) -> Unit)? = null
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile(), notifier = { _, todo, _, onAnswer -> shown += todo.title; answer = onAnswer }, clock = clock)
        try {
            val todo = graph.todoActions.create(NewTodo(title = "Call the bank", createdDateKey = "2026-11-07", dueDateKey = "2026-11-07", dueTime = "16:00"))
            withTimeout(5_000) { while (answer == null) delay(20) }
            assertEquals(listOf("Call the bank"), shown)
            withTimeout(5_000) { while (graph.todoActions.todo(todo.id)!!.reminderFiredAt == null) delay(20) }
            answer!!(ReminderAnswer.DONE)
            withTimeout(5_000) { while (graph.todoActions.todo(todo.id)!!.status != "done") delay(20) }
            assertNotNull(graph.todoActions.todo(todo.id)!!.completedAt)
        } finally {
            shutdown(graph)
        }
    }

    @Test fun aClickedReminderOpensItsTodoAndLeavesItOpen() = runBlocking {
        var answer: ((ReminderAnswer?) -> Unit)? = null
        val opened = java.util.concurrent.atomic.AtomicReference<String>()
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile(), notifier = { _, _, _, onAnswer -> answer = onAnswer }, clock = clock)
        try {
            (graph.reminders as DesktopReminders).onOpen = opened::set
            val todo = graph.todoActions.create(NewTodo(title = "Call the bank", createdDateKey = "2026-11-07", dueDateKey = "2026-11-07", dueTime = "16:00"))
            withTimeout(5_000) { while (answer == null) delay(20) }
            answer!!(ReminderAnswer.OPEN)
            withTimeout(5_000) { while (opened.get() == null) delay(20) }
            assertEquals(todo.id, opened.get())
            assertEquals("open", graph.todoActions.todo(todo.id)!!.status)
        } finally {
            shutdown(graph)
        }
    }

    /** Re-planned from several places at the same moment, as after a sync, it still shows once. */
    @Test fun aReminderPlannedTwiceAtOnceShowsOnce() = runBlocking {
        val shown = java.util.Collections.synchronizedList(mutableListOf<String>())
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile(), notifier = { _, todo, _, _ -> shown += todo.title }, clock = clock)
        try {
            val todo = graph.todoActions.create(NewTodo(title = "Call the bank", createdDateKey = "2026-11-07", dueDateKey = "2026-11-07", dueTime = "16:00"))
            kotlinx.coroutines.coroutineScope { repeat(20) { launch(kotlinx.coroutines.Dispatchers.IO) { graph.todoActions.notifyChanged(setOf(todo.id)) } } }
            withTimeout(5_000) { while (graph.todoActions.todo(todo.id)!!.reminderFiredAt == null) delay(20) }
            delay(300)
            assertEquals(listOf("Call the bank"), shown.toList())
        } finally {
            shutdown(graph)
        }
    }

    /** C-3: a 10:15 meeting in a UTC calendar starts at 16:00 in Kathmandu, and that's when its reminder comes. */
    @Test fun aMeetingFromAnotherTimeZoneRemindsWhenItStarts() = runBlocking {
        val shown = java.util.Collections.synchronizedList(mutableListOf<String>())
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile(), notifier = { title, todo, _, _ -> shown += "$title: ${todo.title}" }, clock = clock)
        try {
            val id = "gcal-1"
            graph.container.repos.calendarLinks.upsert(com.iambishistha.omanote.domain.CalendarLink("$id|a", "todo", id, "a", "primary", "e", fromGoogle = true, sent = com.iambishistha.omanote.domain.SentShape("Standup", "2026-11-07", "10:15"), zone = "UTC"))
            graph.container.repos.todos.upsert(com.iambishistha.omanote.domain.Todo(id = id, title = "Standup", createdDateKey = "2026-11-07", dueDateKey = "2026-11-07", dueTime = "10:15"))
            graph.todoActions.notifyChanged(setOf(id))
            withTimeout(5_000) { while (shown.isEmpty()) delay(20) }
            assertEquals(listOf("Reminder: Standup"), shown.toList())
        } finally {
            shutdown(graph)
        }
    }
}
