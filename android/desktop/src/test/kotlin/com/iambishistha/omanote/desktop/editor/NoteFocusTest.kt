package com.iambishistha.omanote.desktop.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.iambishistha.omanote.desktop.shutdown
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.desktop.DesktopHost
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.domain.toDateKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** A note being edited in a folder opened on the canvas keeps the keyboard through its own autosave. */
@OptIn(ExperimentalTestApi::class)
class NoteFocusTest {
    @get:Rule val rule = createComposeRule()

    @Test fun typingCarriesOnAfterTheNoteSavesItself() {
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile())
        runBlocking {
            graph.userSettings.update { it.copy(onboardingCompleted = true) }
            val day = toDateKey(graph.clock.now(), graph.clock.zone)
            graph.noteActions.create(NewNote(body = "- first\n- second", createdDateKey = day, folderName = "Ideas"))
            // Newer folders beside it: saving puts Ideas ahead of them in "last updated" order.
            for (name in listOf("Work", "Trips", "Books")) { Thread.sleep(5); graph.noteActions.create(NewNote(body = "a note in $name", createdDateKey = day, folderName = name)) }
        }
        rule.setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { OmanoteApp(graph, DesktopHost(graph)) }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Ideas").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Open Ideas").performClick()
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag("note-row"))[0].performMouseInput { doubleClick() }
        rule.waitForIdle()
        rule.waitUntil(3_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().any { it.config.getOrNull(SemanticsProperties.Focused) == true } }
        fun focused() = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }
        val field = rule.onNode(hasSetTextAction() and androidx.compose.ui.test.isFocused())
        field.performTextInput("x")
        // Past the autosave's pause, and long enough for the write to come back from the database.
        repeat(30) { rule.mainClock.advanceTimeBy(100); Thread.sleep(50) }
        rule.waitForIdle()
        val stillFocused = focused()
        assertTrue("the note lost the keyboard after saving itself", stillFocused != null)
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.isFocused()).performTextInput("y")
        rule.waitForIdle()
        repeat(30) { rule.mainClock.advanceTimeBy(100); Thread.sleep(50) }
        val body = runBlocking { graph.repos.notes.observeLive().first().first { it.folderName == "Ideas" }.body }
        assertTrue(body, body.contains("xy"))
    }

    /** The owner's "loses focus in the middle of typing": it was every space typed. */
    @Test fun aSpaceTypedInANoteKeepsItBeingEdited() {
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile())
        runBlocking {
            graph.userSettings.update { it.copy(onboardingCompleted = true) }
            graph.noteActions.create(NewNote(body = "- first\n- second", createdDateKey = toDateKey(graph.clock.now(), graph.clock.zone), folderName = "Ideas"))
        }
        rule.setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { OmanoteApp(graph, DesktopHost(graph)) }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Ideas").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Open Ideas").performClick()
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag("note-row"))[0].performMouseInput { doubleClick() }
        rule.waitUntil(3_000) { rule.onAllNodes(hasSetTextAction() and androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().isNotEmpty() }
        val field = rule.onNode(hasSetTextAction() and androidx.compose.ui.test.isFocused())
        // A real key press, as a keyboard sends it (performTextInput sends no key events).
        field.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Spacebar) }
        rule.waitForIdle()
        assertTrue("a space put the note down", rule.onAllNodes(hasSetTextAction() and androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().isNotEmpty())
        // A tap on the list outside the note still puts it down.
        rule.onAllNodesWithText("Created", substring = true)[0].performMouseInput { click() }
        rule.waitForIdle()
        assertTrue("a tap outside kept the note open", rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
        runBlocking { shutdown(graph) }
    }
}
