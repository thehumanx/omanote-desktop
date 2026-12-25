package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.shell.SideNavCollapse
import com.iambishistha.omanote.ui.shell.SideNavMode
import com.iambishistha.omanote.ui.shell.sideNavMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** The sidebar folds to its icons and back by hand, and stays as it was left. */
class SideNavCollapseTest {
    @get:Rule val rule = createComposeRule()
    private val graph: AppGraph = desktopGraph(Files.createTempDirectory("omanote").toFile()).also { g ->
        runBlocking { g.userSettings.update { it.copy(onboardingCompleted = true) } }
    }

    @After fun close() = runBlocking { shutdown(graph) }

    @Test fun collapsedOnlyNarrowsAFullSidebar() {
        assertEquals(SideNavMode.RAIL, sideNavMode(true, 1280.dp, collapsed = true))
        assertEquals(SideNavMode.FULL, sideNavMode(true, 1280.dp, collapsed = false))
        assertEquals(SideNavMode.NONE, sideNavMode(true, 700.dp, collapsed = true))
        assertEquals(SideNavMode.NONE, sideNavMode(false, 1280.dp, collapsed = true))
    }

    /** An open link narrows omanote; the sidebar keeps its labels while the canvas has room. */
    @Test fun theSidebarStaysFullBesideACanvasWithRoom() {
        for (width in listOf(1100.dp, 990.dp, 800.dp, 760.dp)) assertEquals("$width", SideNavMode.FULL, sideNavMode(true, width))
        assertEquals(SideNavMode.NONE, sideNavMode(true, 759.dp))
    }

    /** With a folder open beside its list, only a window too narrow for all three shrinks it. */
    @Test fun anOpenFolderShrinksItOnlyWhenBothSidesWouldBeTooNarrow() {
        assertEquals(SideNavMode.FULL, sideNavMode(true, 1200.dp, beside = true))
        assertEquals(SideNavMode.FULL, sideNavMode(true, 980.dp, beside = true)) // 740 for the list and the folder
        assertEquals(SideNavMode.RAIL, sideNavMode(true, 979.dp, beside = true))
        assertEquals(SideNavMode.RAIL, sideNavMode(true, 1200.dp, collapsed = true, beside = true))
    }

    /** Folding by hand works at the width an open link leaves, where it once had no button. */
    @Test fun theSidebarFoldsAndUnfoldsBesideALink() {
        show(SideNavCollapse(false) {}, width = 980)
        rule.waitUntil(5_000) { labelled("Todos") }
        near(240f)
        rule.waitUntil(5_000) { disc("Collapse sidebar") }
        rule.onNodeWithContentDescription("Collapse sidebar").performClick()
        rule.waitUntil(5_000) { !labelled("Todos") }
        near(64f)
        rule.waitUntil(5_000) { disc("Expand sidebar") }
        rule.onNodeWithContentDescription("Expand sidebar").performClick()
        rule.waitUntil(5_000) { labelled("Todos") }
    }

    /** The owner's report: opening a tag (or a page) never folds the sidebar, whatever the window's width. */
    @Test fun openingAPageLeavesTheSidebarAlone() {
        val page = runBlocking { graph.pageActions.create(toDateKey(graph.clock.now(), graph.clock.zone)); graph.repos.pages.observeLive().first { it.isNotEmpty() }.first().id }
        show(SideNavCollapse(false) {}, width = 950, page = page)
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Close page").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        assertTrue("its labels still show", labelled("Todos"))
    }

    private fun show(collapse: SideNavCollapse, width: Int = 1280, page: String? = null) = rule.setContent {
        CompositionLocalProvider(
            com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
            com.iambishistha.omanote.ui.shell.LocalSideNavCollapse provides collapse,
            com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
        ) { Box(Modifier.wrapContentSize(androidx.compose.ui.Alignment.TopStart, unbounded = true).requiredSize(width.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph), startPage = page) } }
    }

    private fun disc(label: String) = rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()

    /** The cursor comes to the sidebar's edge at [x], level with the fold disc. */
    private fun near(x: Float) = rule.onRoot().performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(x + 6f, 46f)) }

    private fun labelled(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test fun theSidebarFoldsAndUnfolds() {
        val saved = mutableListOf<Boolean>()
        show(SideNavCollapse(false) { saved += it })
        rule.waitUntil(5_000) { labelled("Todos") }
        assertTrue("the fold hides while the cursor is away", !disc("Collapse sidebar"))
        near(240f)
        rule.waitUntil(5_000) { disc("Collapse sidebar") }
        rule.onNodeWithContentDescription("Collapse sidebar").performClick()
        rule.waitUntil(5_000) { !labelled("Todos") }
        assertEquals(listOf(true), saved)
        near(64f)
        rule.waitUntil(5_000) { disc("Expand sidebar") }
        rule.onNodeWithContentDescription("Expand sidebar").performClick()
        rule.waitUntil(5_000) { labelled("Todos") }
        assertEquals(listOf(true, false), saved)
    }

    @Test fun aCollapsedSidebarOpensCollapsed() {
        show(SideNavCollapse(true) {})
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Todos").fetchSemanticsNodes().isNotEmpty() }
        near(64f)
        rule.waitUntil(5_000) { disc("Expand sidebar") }
        assertTrue("only the icons", !labelled("Todos"))
    }

    @Test fun theCanvasHasNoSecondSearchBesideTheSidebar() {
        show(SideNavCollapse(false) {})
        rule.waitUntil(5_000) { labelled("Todos") }
        assertEquals("only the sidebar's Search", 1, rule.onAllNodesWithContentDescription("Search").fetchSemanticsNodes().size)
    }
}
