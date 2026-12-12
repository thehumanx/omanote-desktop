package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.ui.shell.SideNavCollapse
import com.iambishistha.omanote.ui.shell.SideNavMode
import com.iambishistha.omanote.ui.shell.sideNavMode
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

    private fun show(collapse: SideNavCollapse) = rule.setContent {
        CompositionLocalProvider(
            com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
            com.iambishistha.omanote.ui.shell.LocalSideNavCollapse provides collapse,
            com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
        ) { Box(Modifier.wrapContentSize(androidx.compose.ui.Alignment.TopStart, unbounded = true).requiredSize(1280.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph)) } }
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
