package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.shell.Route
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** With the sidebar showing, a page opens beside the screen it came from and stays as you move around (spec 2026-12-11-page-beside-design). */
class PageBesideTest {
    @get:Rule val rule = createComposeRule()
    private val graph: AppGraph = desktopGraph(Files.createTempDirectory("omanote").toFile()).also { g ->
        runBlocking {
            g.userSettings.update { it.copy(onboardingCompleted = true) }
            g.pageActions.create(toDateKey(g.clock.now(), g.clock.zone))
        }
    }

    @After fun close() = runBlocking { shutdown(graph) }

    private fun show(sideNav: Boolean = true) {
        rule.setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides sideNav,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Pages) }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("pages-card").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("pages-card").onFirst().performClick()
        rule.waitUntil(5_000) { has("Close page") }
    }

    private fun has(description: String) = rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
    private fun listShows() = rule.onAllNodesWithTag("pages-list").fetchSemanticsNodes().isNotEmpty()

    /** The "/" menu sits under its line, the width of the app's other menus, not of the page. */
    @Test fun thePagesSlashMenuIsNarrowAndUnderItsLine() {
        show()
        val line = rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("block-0")))
        line.onFirst().performClick()
        line.onFirst().performTextInput("/")
        rule.waitForIdle()
        javax.imageio.ImageIO.write(rule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().captureToImage().toAwtImage(), "png", java.io.File("build/screenshots/slash-menu.png").apply { parentFile.mkdirs() })
        val menu = rule.onNodeWithTag("slash-menu").fetchSemanticsNode().boundsInWindow
        val at = line.onFirst().fetchSemanticsNode().boundsInWindow
        assertTrue("$menu", menu.width <= with(rule.density) { 240.dp.toPx() })
        assertTrue("$menu under $at", menu.top in at.top..at.bottom + with(rule.density) { 16.dp.toPx() })
    }

    private fun body(text: String) = rule.onNode(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasText(text, substring = true))

    /** The owner: a click anywhere on the page should start writing. */
    @Test fun aClickInTheEmptySpaceWritesAtTheEnd() {
        show()
        rule.onNodeWithTag("page-area").performMouseInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height * 0.8f)) }
        rule.waitForIdle()
        val line = rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("block-0"))).onFirst()
        line.assertIsFocused()
        line.performTextInput("one two")
        rule.waitForIdle()
        // The cursor moved into the text: the same click puts it back at the end.
        body("one two").performKeyInput { repeat(4) { pressKey(androidx.compose.ui.input.key.Key.DirectionLeft) } }
        rule.onNodeWithTag("page-area").performMouseInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height * 0.8f)) }
        rule.waitForIdle()
        body("one two").assertIsFocused().performTextInput("!")
        rule.waitForIdle()
        body("one two!").assertExists()
    }

    /** The owner: what's open beside should look laid on the app, as an open folder does, in every theme. */
    @Test fun theOpenPageStandsOutFromTheScreen() {
        show()
        for ((name, theme, scene) in listOf(Triple("light", "light", "none"), Triple("dark", "dark", "none"), Triple("light-scene", "light", "morning"), Triple("dark-scene", "dark", "morning"))) {
            runBlocking { graph.userSettings.update { it.copy(themeMode = theme, backgroundScene = scene) } }
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(2_000)
            rule.waitForIdle()
            val image = rule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().captureToImage().toAwtImage()
            javax.imageio.ImageIO.write(image, "png", java.io.File("build/screenshots/panel-$name.png").apply { parentFile.mkdirs() })
            val pane = rule.onNodeWithTag("page-beside").fetchSemanticsNode().boundsInRoot
            // A patch of each card, level with each other: the same part of the scene is behind both.
            fun patch(left: Float, top: Float) = buildList { for (x in 0 until 40) for (y in 0 until 60) add(java.awt.Color(image.getRGB((left + x).toInt(), (top + y).toInt())).let { (it.red + it.green + it.blue) / 3 }) }
            val low = pane.bottom - 130
            val sky = pane.top + 240
            when (name) {
                // The quiet grey of an open folder on a light page, a lift in dark.
                "light" -> assertTrue(name, patch(pane.left + 20, sky).average() < patch(pane.left - 60, sky).average() - 4)
                "dark" -> assertTrue(name, patch(pane.left + 20, sky).average() > patch(pane.left - 60, sky).average() + 15)
                "light-scene" -> assertTrue(name, patch(pane.left + 20, low).average() > patch(pane.left - 60, low).average() + 8)
                // Frosted: the stars behind it are gone.
                else -> assertTrue(name, patch(pane.left + 20, sky).let { it.max() - it.min() } * 3 < patch(pane.left - 60, sky).let { it.max() - it.min() })
            }
        }
    }

    /** Icons line up by their drawing, not by the button around them (o-ui-craft, optical.md). */
    @Test fun theHeadersIconsLineUpWithTheText() {
        show()
        fun at(description: String) = rule.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot
        val dp = rule.density.density
        val title = at("Page title")
        val icon = at("Change page icon")
        val close = at("Close page")
        assertTrue("icon $icon on title $title", kotlin.math.abs(icon.center.x - 10 * dp - title.left) <= 1f)
        assertTrue("x $close on title $title", kotlin.math.abs(close.center.x + 5 * dp - title.right) <= 1f)
    }

    @Test fun aPageOpensBesideAndStaysAcrossSections() {
        show()
        assertTrue("the Pages list stays beside the page", listShows())
        assertTrue("in the pane beside", rule.onAllNodesWithTag("page-beside").fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodesWithContentDescription("Todos").onFirst().performClick()
        rule.waitForIdle()
        assertTrue("the page stays open in another section", has("Close page"))
        assertTrue("Todos fills the left", !listShows())
    }

    @Test fun theCloseButtonClosesThePane() {
        show()
        rule.onNodeWithContentDescription("Close page").performClick()
        rule.waitUntil(5_000) { !has("Close page") }
        assertTrue(listShows())
    }

    /** The owner's "the canvas grows, then shrinks back": closing, the screen spread across the whole
     *  card (its left under the sidebar), then snapped into its centred column once the page was gone.
     *  Before the fix the screen's left went -206 … 64, then jumped to 184. */
    @Test fun closingAPageSlidesTheScreenBackWithoutAJump() {
        rule.mainClock.autoAdvance = true
        show()
        rule.waitForIdle()
        fun screen() = rule.onAllNodesWithTag("shell-content").onFirst().fetchSemanticsNode().boundsInRoot
        val sideRight = screen().left // the screen's own left beside the open page: just past the sidebar
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Close page").performClick()
        val lefts = mutableListOf<Float>()
        val widths = mutableListOf<Float>()
        repeat(40) {
            rule.mainClock.advanceTimeBy(16)
            screen().let { lefts += it.left; widths += it.width }
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val settled = screen()
        assertTrue("never left of where it sat beside the page: $lefts", lefts.all { it >= sideRight - 1f })
        assertTrue("one width the whole way (no reflow mid-slide, no snap at the end): $widths", (widths + settled.width).drop(1).all { kotlin.math.abs(it - settled.width) < 1f })
        val steps = (lefts + settled.left).zipWithNext { a, b -> b - a }
        assertTrue("moves right only, in steps: $lefts", steps.all { it >= -0.5f && it < 40f })
    }

    @Test fun deletingThePageClosesItsPane() {
        show()
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.waitUntil(5_000) { !has("Close page") }
        assertTrue("the Undo toast shows", rule.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun aPageMovesOverEverythingInANarrowWindow() {
        show(sideNav = false)
        assertTrue("over everything, not beside", rule.onAllNodesWithTag("page-beside").fetchSemanticsNodes().isEmpty())
    }
}

/** A page only sits beside the screen when it gets room to write; a narrow rail window opens it over everything. */
class PageFitsBesideTest {
    @Test fun aPageNeedsRoomToSitBeside() {
        val rail = com.iambishistha.omanote.ui.shell.SideNavMode.RAIL
        val full = com.iambishistha.omanote.ui.shell.SideNavMode.FULL
        assertTrue(!com.iambishistha.omanote.ui.shell.pageFitsBeside(760.dp, rail)) // 696 left: a 260 page
        assertTrue(com.iambishistha.omanote.ui.shell.pageFitsBeside(1000.dp, rail)) // 936: a 500 page
        assertTrue(com.iambishistha.omanote.ui.shell.pageFitsBeside(1280.dp, full))
        assertTrue(!com.iambishistha.omanote.ui.shell.pageFitsBeside(1280.dp, com.iambishistha.omanote.ui.shell.SideNavMode.NONE))
    }
}
