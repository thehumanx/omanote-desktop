package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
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
