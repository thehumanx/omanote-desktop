package com.iambishistha.omanote.desktop.reminders

import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.desktop.shutdown
import com.iambishistha.omanote.domain.FixedClock
import kotlinx.coroutines.delay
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
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile(), notifier = { todo, _, onAnswer -> shown += todo.title; answer = onAnswer }, clock = clock)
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
}
