package com.iambishistha.omanote.desktop.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.AppContainer
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.AppPlatform
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.calendar.CalendarStateEntity
import com.iambishistha.omanote.data.calendar.CalendarTrouble
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.desktop.DesktopHost
import com.iambishistha.omanote.desktop.DesktopPlatform
import com.iambishistha.omanote.desktop.desktopContainer
import com.iambishistha.omanote.desktop.shutdown
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.SentShape
import com.iambishistha.omanote.domain.linkId
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.system.calendar.CalendarSignIn
import com.iambishistha.omanote.system.calendar.SignInResult
import com.iambishistha.omanote.ui.calendar.CONNECT_FAILED_MESSAGE
import com.iambishistha.omanote.ui.calendar.NOT_ALLOWED_MESSAGE
import com.iambishistha.omanote.ui.shell.LocalContentMaxWidth
import com.iambishistha.omanote.ui.shell.LocalSideNav
import com.iambishistha.omanote.ui.shell.Route
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.graphics.asSkiaBitmap
import java.io.File
import java.nio.file.Files

/** Google Calendar in the whole app, with a stand-in for Google's sign-in and nothing sent anywhere. */
class CalendarSettingsTest {
    @get:Rule val rule = createComposeRule()

    private class StandIn : CalendarSignIn {
        var answer = CompletableDeferred<SignInResult>()
        override val available = true
        override suspend fun signIn() = answer.await()
        override suspend fun token(renew: Boolean): String = throw CalendarTrouble.Offline()
        override suspend fun forget() = Unit
    }

    private val google = StandIn()
    // Midday: at the real time, the 23:00 meeting's reminder came due whenever this ran late in the evening.
    private val clock = java.time.ZonedDateTime.now().with(java.time.LocalTime.NOON).let { com.iambishistha.omanote.domain.FixedClock(it.toInstant().toEpochMilli(), it.zone) }
    private val dir = Files.createTempDirectory("omanote").toFile()
    private val graph = AppGraph(object : AppPlatform by DesktopPlatform(dir) { override fun calendarSignIn(container: AppContainer) = google }, desktopContainer(dir, clock)).also { g ->
        g.container.start()
        runBlocking { g.userSettings.update { it.copy(onboardingCompleted = true, displayName = "Sam", themeMode = "light") } }
    }

    @After fun close() = runBlocking { shutdown(graph) }

    private fun state(vararg values: Pair<String, String>) = runBlocking { for ((k, v) in values) graph.container.db.calendar().setState(k, v) }

    private fun show(width: Int, route: Route) {
        rule.setContent {
            CompositionLocalProvider(LocalSideNav provides (width > 600), LocalContentMaxWidth provides 720.dp) {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph), startRoute = route); com.iambishistha.omanote.platform.MenuHost() }
            }
        }
    }

    private fun await(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** To look at, in build/screenshots-calendar. */
    private fun shot(name: String) {
        rule.waitForIdle()
        val file = File("build/screenshots-calendar").apply { mkdirs() }.resolve("$name.png")
        file.writeBytes(Image.makeFromBitmap(rule.onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun dark() { runBlocking { graph.userSettings.update { it.copy(themeMode = "dark") } } }

    @Test fun connectingWaitsAndSaysWhatWentWrong() {
        show(1000, Route.Settings)
        await("Google Calendar")
        rule.onNodeWithText("Google Calendar").performClick()
        await("Connect"); shot("new")
        rule.onNodeWithText("Connect").performClick()
        await("Waiting for Google…"); shot("waiting")
        rule.onNodeWithText("Cancel").performClick()
        await("Connect")

        rule.onNodeWithText("Connect").performClick()
        await("Waiting for Google…")
        google.answer.complete(SignInResult.NOT_ALLOWED)
        await(NOT_ALLOWED_MESSAGE); shot("not-allowed")

        google.answer = CompletableDeferred(SignInResult.DONE) // and then there's no connection
        rule.onNodeWithText("Connect").performClick()
        await(CONNECT_FAILED_MESSAGE)
        rule.onNodeWithText("Connect").assertIsDisplayed()
    }

    @Test fun connected() {
        state("address" to "sam.rai@example.com", "lastSynced" to (graph.clock.now() - 2 * 60_000).toString(), "account" to "a")
        show(1000, Route.Settings)
        await("Google Calendar")
        rule.onNodeWithText("Google Calendar").performClick()
        await("sa•••••@example.com · Last synced 2 min ago"); shot("connected")
        rule.onNodeWithText("Keep in sync").performClick()
        await("sa•••••@example.com · Paused")
        dark(); shot("paused-dark")
    }

    @Test fun theCanvasLineOpensTheCalendarSettings() {
        state("address" to "sam.rai@example.com", "needsSignIn" to "1", "account" to "a")
        show(1000, Route.Canvas)
        await("GOOGLE CALENDAR"); shot("canvas")
        rule.onNodeWithText("Google needs you to sign in again.", substring = true).performClick()
        await("Sign in"); shot("again")
        rule.onNodeWithText("Sign in").assertIsDisplayed()
    }

    @Test fun onANarrowScreenItScrollsToThem() {
        state("address" to "sam.rai@example.com", "needsSignIn" to "1", "account" to "a")
        show(400, Route.Canvas)
        await("GOOGLE CALENDAR"); shot("canvas-narrow")
        rule.onNodeWithText("Google needs you to sign in again.", substring = true).performClick()
        await("Sign in")
        rule.waitUntil(5_000) { rule.onNodeWithText("Sign in").fetchSemanticsNode().boundsInRoot.let { it.bottom in 100f..700f && it.height > 20f } }
        shot("again-narrow")
        assertTrue(rule.onNodeWithText("Sign in").fetchSemanticsNode().boundsInRoot.top > 0f)
    }

    @Test fun aMeetingOpensWithItsDetails() {
        runBlocking {
            val today = toDateKey(graph.clock.now(), graph.clock.zone)
            val todo = graph.todoActions.create(NewTodo("Design review", today, dueTime = "23:00", folderName = "Synced from GCal"))
            val id = todo.id
            graph.repos.todos.upsert(todo.copy(notes = "Bring the new sidebar and two questions. Notes: https://example.com/doc\n\nVideo call: https://meet.google.com/x\n\nPlace: Room 4, second floor"))
            graph.repos.calendarLinks.upsert(CalendarLink(linkId(id, "a"), "todo", id, "a", "primary", "e", true, sent = SentShape("Design review", today, "23:00")))
        }
        state("address" to "sam.rai@example.com", "account" to "a")
        show(1000, Route.Canvas)
        await("Design review"); shot("canvas-meeting")
        rule.onNodeWithText("Room 4", substring = true).assertDoesNotExist()
        graph.canvasModel.openEditorById(runBlocking { graph.container.db.todos().all().single().row.id })
        await("Join the video call"); shot("editor")
        rule.onNodeWithText("From Google Calendar. What you change here changes there too.").assertIsDisplayed()
        dark(); shot("editor-dark")
    }
}
