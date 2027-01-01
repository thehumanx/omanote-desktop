package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.bookmark.NewBookmark
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.shell.Route
import com.iambishistha.omanote.ui.shell.SideTabs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** The Zen-style shell (spec 2026-12-11-zen-shell-design): open pages as tabs, pinned links, tiles. */
class ZenShellTest {
    @get:Rule val rule = createComposeRule()
    private val graph: AppGraph = desktopGraph(Files.createTempDirectory("omanote").toFile())
    private val today = toDateKey(graph.clock.now(), graph.clock.zone)
    private val pageId = runBlocking {
        graph.userSettings.update { it.copy(onboardingCompleted = true) }
        graph.pageActions.create(today)
        graph.repos.pages.observeLive().first { it.isNotEmpty() }.first().id
    }
    private val saved = mutableListOf<Pair<List<String>, List<String>>>()

    @After fun close() = runBlocking { shutdown(graph) }

    private fun show(tabs: SideTabs, start: Route? = null, width: Int = 1280) = rule.setContent {
        CompositionLocalProvider(
            com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
            com.iambishistha.omanote.ui.shell.LocalSideTabs provides tabs,
            com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
        ) { Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph), startRoute = start) } }
    }

    private fun has(description: String) = rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    /** The owner: a tally of notes or bookmarks asks nothing of you; only open todos (and this week's events) count. */
    @Test fun theSidebarCountsOpenTodosButNotNotes() {
        runBlocking {
            graph.todoActions.create(com.iambishistha.omanote.data.todo.NewTodo(title = "Pay rent", createdDateKey = today))
            repeat(2) { graph.noteActions.create(com.iambishistha.omanote.data.note.NewNote(body = "note $it", createdDateKey = today)) }
        }
        show(SideTabs(emptyList(), emptyList()) { _, _ -> })
        rule.waitUntil(5_000) { rule.onAllNodesWithText("1").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("the notes' 2 isn't shown", rule.onAllNodesWithText("2").fetchSemanticsNodes().isEmpty())
    }

    @Test fun openingAPageGivesItATabAndClosingItClosesTheTab() {
        val tabs = SideTabs(emptyList(), emptyList()) { p, l -> saved += p to l }
        // Within the test's 1024 window, so the page's ✕ can be clicked (the rail shows there).
        show(tabs, Route.Pages, width = 1020)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("pages-card").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("pages-card").onFirst().performClick()
        rule.waitUntil(5_000) { has("Close page") }
        rule.waitForIdle()
        assertEquals(listOf(pageId), tabs.pages.toList())
        assertEquals(listOf(pageId) to emptyList<String>(), saved.last())
        rule.onAllNodesWithContentDescription("Close page").onFirst().performClick()
        rule.waitUntil(5_000) { !has("Close page") }
        assertTrue("the page's ✕ closes its tab", tabs.pages.isEmpty())
    }

    @Test fun aTabReopensItsPageAfterARestart() {
        show(SideTabs(listOf(pageId), emptyList()) { _, _ -> })
        rule.waitUntil(5_000) { has("Untitled page") }
        rule.onAllNodesWithContentDescription("Untitled page").onFirst().performClick()
        rule.waitUntil(5_000) { has("Close page") }
    }

    @Test fun aGoneTabCloses() {
        val tabs = SideTabs(listOf(pageId, "gone"), listOf("gone-too")) { _, _ -> }
        show(tabs)
        rule.waitUntil(5_000) { tabs.pages.size == 1 && tabs.links.isEmpty() }
        assertEquals(listOf(pageId), tabs.pages.toList())
    }

    @Test fun aPinnedLinkSitsInTheSidebar() {
        val link = runBlocking { graph.bookmarkActions.create(NewBookmark(url = "https://example.com/omanote", createdDateKey = today)) }
        val tabs = SideTabs(emptyList(), listOf(link.id)) { _, _ -> }
        show(tabs)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Pinned").fetchSemanticsNodes().isNotEmpty() }
        tabs.unpin(link.id)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Pinned").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun aPinnedPageSitsInTheSidebarOnce() {
        // Open and pinned: one row, under Pinned.
        show(SideTabs(listOf(pageId), emptyList()) { _, _ -> })
        rule.waitUntil(5_000) { has("Untitled page") }
        assertTrue(rule.onAllNodesWithText("Pinned").fetchSemanticsNodes().isEmpty())
        runBlocking { graph.pageActions.setFlags(pageId, pinned = true) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Pinned").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithContentDescription("Untitled page").fetchSemanticsNodes().size)
        rule.onAllNodesWithContentDescription("Untitled page").onFirst().performClick()
        rule.waitUntil(5_000) { has("Unpin Untitled page") }
        rule.onAllNodesWithContentDescription("Unpin Untitled page").onFirst().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Pinned").fetchSemanticsNodes().isEmpty() }
        assertTrue("unpinned, it's still open", has("Untitled page"))
        assertEquals(false, runBlocking { graph.repos.pages.observeLive().first().first { it.id == pageId }.pinned })
    }

    @Test fun tilesShowTheSectionsWithoutTheirNames() {
        runBlocking { graph.userSettings.update { it.copy(sidebarStyle = "tiles") } }
        show(SideTabs(emptyList(), emptyList()) { _, _ -> })
        rule.waitUntil(5_000) { has("Todos") }
        assertTrue("no name under a tile", rule.onAllNodesWithText("Todos").fetchSemanticsNodes().isEmpty())
        rule.onAllNodesWithContentDescription("Todos").onFirst().performClick()
        // Todos opens: its heading names it.
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Todos").fetchSemanticsNodes().isNotEmpty() }
    }
}
