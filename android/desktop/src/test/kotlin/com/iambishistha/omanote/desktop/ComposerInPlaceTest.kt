package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.composer.DraftMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** The composer opens in the bar's own place and grows from there (spec 2027-01-01-composer-in-place-design). */
class ComposerInPlaceTest {
    @get:Rule val rule = createComposeRule()
    private val graph = desktopGraph(Files.createTempDirectory("omanote").toFile()).also { g ->
        runBlocking {
            g.userSettings.update { it.copy(onboardingCompleted = true) }
            val today = toDateKey(g.clock.now(), g.clock.zone)
            for (i in 1..14) g.todoActions.create(NewTodo(title = "Task $i", createdDateKey = today, folderName = "Work"))
        }
    }

    @After fun close() = runBlocking { shutdown(graph) }

    private fun show(width: Dp = 980.dp, height: Dp = 760.dp, sideNav: Boolean = true) {
        rule.setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides sideNav,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { Box(Modifier.testTag("window").requiredSize(width, height)) { OmanoteApp(graph, DesktopHost(graph)) } }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Task 1").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun slip() = rule.onAllNodesWithText("What's on your mind?", substring = true).onFirst()
    private fun open(mode: DraftMode) { graph.composerModel.openIn(mode); slip().performClick(); rule.waitForIdle() }
    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun box() = bounds("composer-panel")
    private fun up() = rule.onAllNodesWithTag("composer-panel").fetchSemanticsNodes().isNotEmpty()
    private fun note() = rule.onNode(hasSetTextAction())
    private fun line() = rule.onNode(hasSetTextAction() and hasContentDescription("Todo line"))
    private fun shot(name: String) = javax.imageio.ImageIO.write(rule.onNodeWithTag("window").captureToImage().toAwtImage(), "png", java.io.File("build/screenshots/$name.png").apply { parentFile.mkdirs() })

    @Test fun opensWhereTheBarIs() {
        show()
        val bar = slip().fetchSemanticsNode().boundsInRoot
        open(DraftMode.NOTE)
        shot("composer-open")
        val box = box()
        assertEquals("same foot", bar.bottom, box.bottom, 2f)
        assertEquals("same left", bar.left, box.left, 2f)
        assertEquals("same right", bar.right, box.right, 2f)
        assertTrue("one line tall: ${box.height} beside ${bar.height}", box.height < bar.height * 1.4f)
    }

    @Test fun growsWithTheTextAndStops() {
        show()
        open(DraftMode.NOTE)
        val one = box()
        note().performTextInput("a\nb\nc\nd")
        rule.waitForIdle()
        val four = box()
        assertTrue("taller", four.height > one.height * 2)
        assertEquals("upward", one.bottom, four.bottom, 1f)
        note().performTextInput((1..40).joinToString("\n", prefix = "\n") { "line $it" })
        rule.waitForIdle()
        shot("composer-long")
        val window = bounds("window")
        assertTrue("stops: ${box().height} of ${window.height}", box().height <= window.height * 0.62f)
    }

    /** The owner: the folder comes from behind the box, never seen under it. */
    @Test fun theTabNeverShowsBelowTheBox() {
        show()
        graph.composerModel.openIn(DraftMode.NOTE)
        rule.mainClock.autoAdvance = false
        slip().performClick()
        repeat(40) {
            rule.mainClock.advanceTimeByFrame()
            if (up()) assertTrue("frame $it", bounds("composer-tab").bottom < box().bottom && bounds("composer-tab").bottom <= box().top + with(rule.density) { 17.dp.toPx() })
            if (it == 8) shot("composer-opening")
        }
        rule.mainClock.autoAdvance = true
    }

    @Test fun aTapOutsideOnlyCloses() {
        show()
        open(DraftMode.NOTE)
        val check = rule.onNodeWithContentDescription("Open Work").fetchSemanticsNode().boundsInRoot
        val window = bounds("window")
        rule.onNodeWithTag("window").performTouchInput { click(check.center - Offset(window.left, window.top)) }
        rule.waitForIdle()
        assertTrue("closed", !up())
        assertTrue("and didn't open the folder it landed on", rule.onAllNodesWithContentDescription("Close folder").fetchSemanticsNodes().isEmpty())
    }

    @Test fun closingGivesTheBarBack() {
        show()
        open(DraftMode.NOTE)
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        assertTrue(!up())
        slip().performClick()
        rule.waitForIdle()
        assertTrue("and it opens again", up())
    }

    @Test fun staysOpenAfterASave() {
        show()
        open(DraftMode.TODO)
        line().performTextInput("water the plants")
        line().performImeAction()
        rule.waitUntil(3_000) { rule.onAllNodesWithText("water the plants").fetchSemanticsNodes().isNotEmpty() && !graph.composerModel.canSave }
        rule.waitForIdle()
        shot("composer-saved")
        assertTrue("still open", up())
        val saved = rule.onAllNodesWithText("water the plants").onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("the new one is in view above it: $saved over ${bounds("composer-tab")}", saved.height > 0 && saved.bottom <= bounds("composer-tab").top + 1)
    }

    @Test fun theBarShowsTheDraft() {
        show()
        open(DraftMode.TODO)
        line().performTextInput("call the bank tomorrow 5pm")
        rule.waitForIdle()
        shot("composer-todo")
        rule.onNodeWithText("Tomorrow, 5", substring = true).assertExists()
        rule.onNodeWithTag("composer-outside").performTouchInput { click(Offset(width / 2f, 20f)) }
        rule.waitForIdle()
        shot("composer-draft")
        rule.onNodeWithText("Draft").assertExists()
        rule.onNodeWithText("call the bank tomorrow 5pm").assertExists()
    }

    @Test fun pickingAFolderKeepsTheTextInView() {
        show()
        open(DraftMode.NOTE)
        note().performTextInput((1..40).joinToString("\n") { "line $it" })
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Folder:", substring = true).performClick()
        rule.waitForIdle()
        shot("composer-folders")
        rule.onNodeWithText("New folder").assertExists()
        assertTrue("the text stays", box().height > with(rule.density) { 48.dp.toPx() })
        assertTrue("on screen", bounds("composer-tab").top >= bounds("window").top)
        assertTrue(rule.onAllNodesWithContentDescription("Save").fetchSemanticsNodes().isNotEmpty())
    }

    /** The bug that started this: in a smaller window the composer's Save ran off the right edge. */
    @Test fun staysInsideANarrowWindow() {
        show(width = 700.dp)
        open(DraftMode.NOTE)
        shot("composer-narrow")
        assertTrue("${box()} in ${bounds("window")}", box().right < bounds("window").right)
    }

    @Test fun onAPhone() {
        show(width = 390.dp, sideNav = false)
        open(DraftMode.TODO)
        shot("composer-phone")
        assertTrue(box().left > bounds("window").left && box().right < bounds("window").right)
    }

    /** The walkthrough's second step: its card clear of the box, and a tap outside doesn't close it. */
    @Test fun theWalkthroughPointsAtTheComposer() {
        rule.setContent {
            CompositionLocalProvider(com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp) {
                Box(Modifier.testTag("window").requiredSize(980.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph)) }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { graph.startTour(); graph.tour.begin() }
        rule.waitForIdle()
        slip().performClick()
        rule.waitForIdle()
        shot("composer-tour")
        rule.onNodeWithTag("window").performTouchInput { click(Offset(width / 2f, 60f)) }
        rule.waitForIdle()
        assertTrue("still there", up())
    }

    @Test fun inLight() {
        runBlocking { graph.userSettings.update { it.copy(themeMode = "light") } }
        show()
        open(DraftMode.TODO)
        rule.onNodeWithContentDescription("Folder:", substring = true).performClick()
        rule.waitForIdle()
        shot("composer-light")
        assertTrue(up())
    }

    @Test fun overAScene() {
        runBlocking { graph.userSettings.update { it.copy(themeMode = "light", backgroundScene = "morning") } }
        show()
        open(DraftMode.BOOKMARK)
        rule.onNode(hasSetTextAction()).performTextInput("omanote.com")
        rule.waitForIdle()
        shot("composer-scene")
        assertTrue(up())
    }

    /** Editing keeps its panel; it had the same run-off in a window without much room beside the sidebar. */
    @Test fun anEditorFitsBesideTheSidebar() {
        rule.setContent {
            com.iambishistha.omanote.ui.theme.OmanoteTheme(dark = false) {
                Box(Modifier.testTag("window").requiredSize(700.dp, 600.dp)) {
                    CompositionLocalProvider(com.iambishistha.omanote.ui.shell.LocalSideInset provides 240.dp) {
                        com.iambishistha.omanote.ui.composer.ComposerPanel(onDismiss = {}, onSave = {}, canSave = true, header = {}) { androidx.compose.material3.Text("Words") }
                    }
                    com.iambishistha.omanote.platform.MenuHost()
                }
            }
        }
        rule.waitForIdle()
        assertTrue("${box()} in ${bounds("window")}", box().right <= bounds("window").right && box().left >= bounds("window").left + with(rule.density) { 240.dp.toPx() })
    }
}
