package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.shell.LocalContentMaxWidth
import com.iambishistha.omanote.ui.shell.LocalSideNav
import com.iambishistha.omanote.ui.shell.Route
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** With no room for the panel, a tag's items rise in a sheet that stays inside the screen's rounded card. */
class TagSheetTest {
    @get:Rule val rule = createComposeRule()
    private val graph = desktopGraph(Files.createTempDirectory("omanote").toFile()).also { g ->
        runBlocking {
            g.userSettings.update { it.copy(onboardingCompleted = true) }
            g.noteActions.create(NewNote(body = "this is the #hashtag", createdDateKey = toDateKey(g.clock.now(), g.clock.zone)))
        }
    }

    @After fun close() = runBlocking { shutdown(graph) }

    @Test fun theSheetKeepsToTheScreensCard() {
        rule.setContent {
            CompositionLocalProvider(LocalSideNav provides true, LocalContentMaxWidth provides 720.dp) {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(864.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Explore()) }
            }
        }
        rule.waitUntil(5_000) { graph.exploreModel.state.value.tags.isNotEmpty() }
        rule.runOnIdle { graph.exploreModel.selected.value = "hashtag" }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Tagged items").fetchSemanticsNodes().isNotEmpty() }
        val sheet = rule.onNodeWithContentDescription("Tagged items").fetchSemanticsNode().boundsInRoot
        assertEquals("from the sidebar", 240f, sheet.left, 1f)
        assertEquals("to the card's right edge", 856f, sheet.right, 1f)
        assertEquals("and its foot", 752f, sheet.bottom, 1f)
    }

    /** Where the drawer's top edge is on each of the next frames; null once it's gone. */
    private fun tops(frames: Int = 45): List<Float?> = List(frames) {
        rule.mainClock.advanceTimeByFrame()
        rule.onAllNodesWithContentDescription("Tagged items").fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
    }

    @Test fun theDrawerGlidesUpAndBackDown() {
        rule.setContent {
            CompositionLocalProvider(LocalSideNav provides true, LocalContentMaxWidth provides 720.dp) {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(864.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Explore()) }
            }
        }
        rule.waitUntil(5_000) { graph.exploreModel.state.value.tags.isNotEmpty() }
        rule.mainClock.autoAdvance = false
        graph.exploreModel.selected.value = "hashtag"
        val up = tops().filterNotNull()
        val rest = up.last()
        assertTrue("starts at the card's foot: $up", up.first() > 740f)
        assertTrue("rises over many frames: $up", up.distinct().size >= 10)
        assertEquals("only ever upwards", up.sortedDescending(), up)

        graph.exploreModel.selected.value = null
        val down = tops()
        val seen = down.filterNotNull()
        assertTrue("sinks over many frames from $rest: $down", seen.distinct().size >= 10)
        assertEquals("only ever downwards", seen.sorted(), seen)
        assertNull("and is gone", down.last())
    }
}
