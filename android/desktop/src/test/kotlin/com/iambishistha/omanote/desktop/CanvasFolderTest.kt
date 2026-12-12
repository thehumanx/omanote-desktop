package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.domain.toDateKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** A folder opened on the canvas opens there, over the canvas, with the sidebar showing too. */
class CanvasFolderTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aCanvasFolderOpensOnTheCanvas() {
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile())
        runBlocking {
            graph.userSettings.update { it.copy(onboardingCompleted = true) }
            graph.todoActions.create(NewTodo(title = "Send the report", createdDateKey = toDateKey(graph.clock.now(), graph.clock.zone), folderName = "Work"))
        }
        rule.setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { OmanoteApp(graph, DesktopHost(graph)) }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Send the report").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Open Work").performClick()
        rule.waitForIdle()
        // Still the canvas: its capture bar is there (a section shows its add pill instead).
        assertTrue("left the canvas", rule.onAllNodesWithText("What's on your mind?", substring = true).fetchSemanticsNodes().isNotEmpty())
        runBlocking { shutdown(graph) }
    }
}
