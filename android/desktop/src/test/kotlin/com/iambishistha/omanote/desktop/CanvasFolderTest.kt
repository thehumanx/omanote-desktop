package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.domain.FolderTarget
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.composer.DraftMode
import com.iambishistha.omanote.ui.folders.PanelItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/**
 * A folder opened on the canvas opens in the right panel when the window has room for it, and
 * lifts over the canvas when it hasn't (spec 2026-12-22-folder-panel-design).
 */
class CanvasFolderTest {
    @get:Rule val rule = createComposeRule()
    private val graph = desktopGraph(Files.createTempDirectory("omanote").toFile()).also { g ->
        runBlocking {
            g.userSettings.update { it.copy(onboardingCompleted = true) }
            g.todoActions.create(NewTodo(title = "Send the report", createdDateKey = toDateKey(g.clock.now(), g.clock.zone), folderName = "Work"))
        }
    }

    @After fun close() = runBlocking { shutdown(graph) }

    private fun show(sideNav: Boolean) {
        rule.setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides sideNav,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { OmanoteApp(graph, DesktopHost(graph)) }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Send the report").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Open Work").performClick()
        rule.waitForIdle()
    }

    private fun inPanel() = rule.onAllNodesWithTag("page-beside").fetchSemanticsNodes().isNotEmpty()
    private fun canvasShows() = rule.onAllNodesWithText("What's on your mind?", substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun aCanvasFolderOpensInThePanelBesideTheCanvas() {
        show(sideNav = true)
        assertTrue("in the panel", inPanel())
        assertTrue("the canvas stays beside it", canvasShows())
        assertTrue("with the page's ✕", rule.onAllNodesWithContentDescription("Close folder").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun theComposerOpensInTheFolderInThePanel() {
        show(sideNav = true)
        // The composer was last on a note: opening it now starts a todo in Work.
        graph.composerModel.openIn(DraftMode.NOTE)
        rule.onAllNodesWithText("What's on your mind?", substring = true).onFirst().performClick()
        rule.waitForIdle()
        assertEquals(DraftMode.TODO, graph.composerModel.mode)
        assertEquals("Work", graph.composerModel.folderText)
    }

    @Test fun theCloseButtonClosesThePanel() {
        show(sideNav = true)
        rule.onAllNodesWithContentDescription("Close folder").onFirst().performClick()
        rule.waitUntil(3_000) { !inPanel() }
    }

    /** Beside the sidebar, in a window too narrow for both: as far from its card's top as from its side. */
    @Test fun aLiftedFolderKeepsItsGapFromTheCardsTop() {
        rule.setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("window").requiredSize(780.dp, 700.dp)) { OmanoteApp(graph, DesktopHost(graph)) }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Send the report").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Open Work").performClick()
        rule.waitForIdle()
        assertTrue("lifted, not in the panel", !inPanel())
        val image = rule.onNodeWithTag("window").captureToImage().toAwtImage()
        javax.imageio.ImageIO.write(image, "png", java.io.File("build/screenshots/lifted-folder.png").apply { parentFile.mkdirs() })
        val folder = rule.onNodeWithTag("lifted-folder", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val window = rule.onNodeWithTag("window").fetchSemanticsNode().boundsInRoot
        assertEquals(with(rule.density) { (com.iambishistha.omanote.ui.shell.FRAME_INSET + 16.dp).toPx() }, folder.top - window.top, 1f)
    }

    @Test fun withoutRoomAFolderLiftsOverTheCanvas() {
        show(sideNav = false)
        assertTrue("not in a panel", !inPanel())
        assertTrue("still the canvas", canvasShows())
        assertTrue("lifted, with its todos", rule.onAllNodesWithText("Send the report").fetchSemanticsNodes().size >= 2)
        // Its ✕ puts it back down.
        rule.onNodeWithContentDescription("Close folder").performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithContentDescription("Close folder").fetchSemanticsNodes().isEmpty() }
        assertEquals("only the canvas's", 1, rule.onAllNodesWithText("Send the report").fetchSemanticsNodes().size)
    }
}

/** A folder or tag in the panel is named by an id a page's can't be mistaken for. */
class PanelItemTest {
    @Test fun idsGoBothWays() {
        val folder = PanelItem.Folder(FolderTarget("note", "Trips: 2027"))
        assertEquals(folder, PanelItem.of(PanelItem.id(folder)))
        assertEquals(PanelItem.Tag("bench"), PanelItem.of(PanelItem.id(PanelItem.Tag("bench"))))
        assertNull("a page's id", PanelItem.of("k17a9c2e0"))
    }
}
