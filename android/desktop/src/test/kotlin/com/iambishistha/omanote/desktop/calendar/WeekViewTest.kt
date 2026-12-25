package com.iambishistha.omanote.desktop.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.event.NewEvent
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.desktop.DesktopHost
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.desktop.shutdown
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.FixedClock
import com.iambishistha.omanote.domain.SentShape
import com.iambishistha.omanote.domain.linkId
import com.iambishistha.omanote.platform.MenuHost
import com.iambishistha.omanote.ui.events.weekDates
import com.iambishistha.omanote.ui.shell.LocalContentMaxWidth
import com.iambishistha.omanote.ui.shell.LocalSideNav
import com.iambishistha.omanote.ui.shell.Route
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneId

/** The week in Events, in the whole app (spec 2026-12-24-week-view-design). Pictures go to build/screenshots-week. */
@OptIn(ExperimentalTestApi::class)
class WeekViewTest {
    @get:Rule val rule = createComposeRule()
    private val zone = ZoneId.of("Asia/Kathmandu")
    private val today = "2026-12-24"
    private fun at(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()
    private val graph = desktopGraph(Files.createTempDirectory("omanote").toFile(), clock = FixedClock(at("2026-12-24T10:50"), zone)).also { g ->
        runBlocking { g.userSettings.update { it.copy(onboardingCompleted = true, displayName = "Sam", themeMode = "light", backgroundScene = "aurora") } }
    }
    private val days = weekDates(today, 0)
    private var width by mutableStateOf(1700)

    /** The test window is 1024 by 768 and the mouse stays inside it: the whole app, drawn smaller. */
    private val scale = 0.6f

    @After fun close() = runBlocking { shutdown(graph) }

    private fun todo(title: String, day: String, time: String? = null, minutes: Int = 0, folder: String = "Others", done: Boolean = false) = runBlocking {
        val t = graph.todoActions.create(NewTodo(title, today, dueDateKey = day, dueTime = time, folderName = folder))
        if (minutes > 0) graph.repos.calendarLinks.upsert(CalendarLink(linkId(t.id, "a"), "todo", t.id, "a", "primary", t.id, true, sent = SentShape(title, day, time), minutes = minutes))
        if (done) graph.repos.todos.upsert(t.copy(status = "done", completedAt = at("2026-12-21T12:00")))
        t
    }

    private fun fill() = runBlocking {
        graph.folderActions.create("Synced from GCal", color = "sky")
        graph.folderActions.create("Bills", color = "rose")
        graph.folderActions.create("Home", color = "emerald")
        val g = "Synced from GCal"
        for (i in 1..3) todo("Standup", days[i], "10:00", 30, g, done = true)
        todo("Standup", today, "10:00", 30, g); todo("Standup", "2026-12-25", "10:00", 30, g)
        todo("Design review", days[2], "14:00", 60, g, done = true)
        todo("Planning with Ana", today, "14:00", 90, g); todo("Call with the printer", today, "14:30", 60, g)
        todo("Pay the rent", days[1], "17:00", folder = "Bills", done = true); todo("Call the bank", today, "11:30", folder = "Bills")
        todo("Lunch with Sam", days[3], "12:00", done = true); todo("Play the game", "2026-12-25", "18:00")
        todo("Farmers market", "2026-12-26", "09:00", 120, g); todo("Christmas", "2026-12-25", minutes = 1440, folder = g)
        todo("Send the invoice", today); todo("Water the plants", days[1], folder = "Home", done = true)
        graph.eventActions.create(NewEvent("Finished the first draft", days[3], at("${days[3]}T18:45")))
    }

    private fun show(w: Int = 1700) {
        width = w
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(scale), LocalSideNav provides true, LocalContentMaxWidth provides 720.dp) {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 960.dp)) { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Events); MenuHost() }
            }
        }
    }

    private fun await(what: () -> Boolean) = rule.waitUntil(5_000) { what() }
    private fun awaitText(text: String) = await { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun awaitWeek() = await { rule.onAllNodesWithTag("week").fetchSemanticsNodes().isNotEmpty() }

    private fun shot(name: String) {
        rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle()
        val file = File("build/screenshots-week").apply { mkdirs() }.resolve("$name.png")
        file.writeBytes(Image.makeFromBitmap(rule.onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    @Test fun aFullWeekLooksAsDrawn() {
        fill(); show(); awaitWeek(); awaitText("Planning with Ana"); shot("light")
        rule.onNodeWithText("Dec 20 – 26, 2026").assertExists()
        runBlocking { graph.userSettings.update { it.copy(themeMode = "dark") } }; shot("dark")
        runBlocking { graph.userSettings.update { it.copy(backgroundScene = "none") } }; shot("dark-plain")
        runBlocking { graph.userSettings.update { it.copy(themeMode = "light") } }; shot("light-plain")
        width = 1100; rule.waitForIdle(); shot("light-1100")
        rule.onNodeWithContentDescription("Timeline view").performClick(); shot("timeline")
    }

    @Test fun aWindowTooNarrowForSevenDaysKeepsTheList() {
        todo("Call the bank", today, "11:30")
        show(900); awaitText("Call the bank")
        rule.onNodeWithTag("week").assertDoesNotExist()
        rule.onNodeWithContentDescription("Calendar view").assertExists()
        width = 1700; awaitWeek()
    }

    @Test fun steppingGoesAWeekAtATimeAndTodayComesBack() {
        todo("Call the bank", today, "11:30"); todo("New year", "2027-01-01")
        show(); awaitText("Call the bank")
        rule.onNodeWithContentDescription("Next week").performClick(); awaitText("New year")
        rule.onNodeWithText("Dec 27, 2026 – Jan 2, 2027").assertExists()
        rule.onNodeWithText("Call the bank").assertDoesNotExist()
        // The sidebar has a "Today" too: the week's is the one beside the steps.
        val step = rule.onNodeWithContentDescription("Next week").fetchSemanticsNode().boundsInRoot
        val all = rule.onAllNodesWithText("Today")
        all[all.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.center.y in step.top..step.bottom && it.boundsInRoot.right <= step.left + 1 && it.boundsInRoot.left > 200 }].performClick()
        awaitText("Call the bank")
    }

    @Test fun clickingATodoOpensItAndItsCircleTicksIt() {
        todo("Call the bank", today, "11:30"); show(); awaitText("Call the bank")
        rule.onNodeWithContentDescription("Complete Call the bank").performClick()
        await { rule.onAllNodesWithContentDescription("Reopen Call the bank").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Reopen Call the bank").performClick()
        await { rule.onAllNodesWithContentDescription("Complete Call the bank").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Call the bank").performClick()
        await { graph.todosModel.editing.value != null }
        await { rule.onAllNodesWithContentDescription("Todo title").fetchSemanticsNodes().isNotEmpty() }; shot("editor")
    }

    @Test fun clickingAnEmptyTimeWritesATodoThere() {
        fill(); show(); awaitText("Planning with Ana")
        val column = rule.onNodeWithTag("hours-2026-12-25")
        // The mouse is placed from the column's visible top, and the morning is scrolled away.
        val y = 48 * 13.25f * scale + column.fetchSemanticsNode().let { it.positionInRoot.y - it.boundsInRoot.top }
        val x = column.fetchSemanticsNode().boundsInRoot.width / 2
        column.performMouseInput { moveTo(Offset(x, y)) }
        assertEquals("beside the hour, and under the pointer", 2, rule.onAllNodesWithText("1PM", useUnmergedTree = true).fetchSemanticsNodes().size); shot("hover")
        column.performMouseInput { click(Offset(x, y)) }
        await { graph.composerModel.slot != null }
        assertEquals("2026-12-25" to "13:00", graph.composerModel.slot!!.let { it.day to it.time })
        awaitText("Fri, Dec 25, 1PM"); shot("plan")
        graph.composerModel.lines[0].text = "Bake a cake"
        runBlocking { graph.composerModel.commit(today, emptyList()) }
        awaitText("Bake a cake")
        val made = runBlocking { graph.container.db.todos().all() }.map { it.row }.single { it.title == "Bake a cake" }
        assertEquals("2026-12-25" to "13:00", made.dueDateKey to made.dueTime)
    }

    @Test fun theHeadingStaysWhileTheHoursScroll() {
        show(); awaitWeek(); rule.waitForIdle()
        val before = rule.onNodeWithTag("week").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("week").performMouseInput { moveTo(center); repeat(6) { scroll(3f) } }
        rule.waitForIdle()
        assertEquals(before, rule.onNodeWithTag("week").fetchSemanticsNode().boundsInRoot)
        assertTrue("the whole width", before.width > 1400f * scale)
    }
}
