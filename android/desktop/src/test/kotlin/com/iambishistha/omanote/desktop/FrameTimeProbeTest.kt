package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithContent
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.shell.Route
import com.iambishistha.omanote.ui.shell.SideNavCollapse
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.nio.file.Files

/**
 * Probe, not a check: CPU time per frame of the shell's animations, drawn on the CPU at 1440×900.
 * Runs only with OMANOTE_PROBE=1 and prints PROBE lines. Scene numbers are mostly the CPU drawing the
 * scene's shader, which a graphics card does in about a millisecond; compare a run against redraw-only.
 */
@OptIn(ExperimentalTestApi::class)
class FrameTimeProbeTest {
    private fun graph(scene: String) = desktopGraph(Files.createTempDirectory("omanote").toFile()).also { g ->
        runBlocking {
            g.userSettings.update { it.copy(onboardingCompleted = true, backgroundScene = scene) }
            repeat(3) { g.pageActions.create(toDateKey(g.clock.now(), g.clock.zone)) }
        }
    }

    private fun report(name: String, ms: List<Double>) {
        val s = ms.sorted()
        println("PROBE $name frames=${ms.size} median=${"%.1f".format(s[s.size / 2])} p90=${"%.1f".format(s[(s.size * 9) / 10])} max=${"%.1f".format(s.last())} over16=${ms.count { it > 16.7 }} :: ${ms.joinToString(" ") { "%.0f".format(it) }}")
    }

    private fun androidx.compose.ui.test.ComposeUiTest.frames(n: Int = 24): List<Double> = List(n) {
        val t = System.nanoTime()
        mainClock.advanceTimeByFrame()
        waitForIdle()
        (System.nanoTime() - t) / 1e6
    }

    private fun foldRun(scene: String) = runDesktopComposeUiTest(width = 1440, height = 900) {
        val g = graph(scene)
        var collapsed by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalSideNavCollapse provides SideNavCollapse(collapsed) { collapsed = it },
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { OmanoteApp(g, DesktopHost(g), startRoute = Route.Pages) }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("pages-card").fetchSemanticsNodes().isNotEmpty() }
        mainClock.autoAdvance = false
        repeat(3) { i ->
            collapsed = true; val fold = frames()
            collapsed = false; val unfold = frames()
            if (i == 2) { report("fold[$scene]", fold); report("unfold[$scene]", unfold) }
        }
        mainClock.autoAdvance = true
        runBlocking { shutdown(g) }
    }

    private fun pageRun(scene: String) = runDesktopComposeUiTest(width = 1440, height = 900) {
        val g = graph(scene)
        setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { OmanoteApp(g, DesktopHost(g), startRoute = Route.Pages) }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("pages-card").fetchSemanticsNodes().isNotEmpty() }
        repeat(3) { i ->
            mainClock.autoAdvance = false
            onAllNodesWithTag("pages-card").onFirst().performClick()
            val open = frames(30)
            onNodeWithContentDescription("Close page").performClick()
            val close = frames(30)
            mainClock.autoAdvance = true
            waitForIdle()
            if (i == 2) { report("page-open[$scene]", open); report("page-close[$scene]", close) }
        }
        runBlocking { shutdown(g) }
    }

    /** A frame with nothing moving: what one redraw of the whole window costs. */
    private fun idleRun(scene: String) = runDesktopComposeUiTest(width = 1440, height = 900) {
        val g = graph(scene)
        var tick by mutableStateOf(0)
        setContent {
            CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
            ) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.drawWithContent { tick.hashCode(); drawContent() }) { OmanoteApp(g, DesktopHost(g), startRoute = Route.Pages) } }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("pages-card").fetchSemanticsNodes().isNotEmpty() }
        mainClock.autoAdvance = false
        repeat(2) { frames(10) }
        val ms = List(24) { tick++; frames(1).single() }
        report("redraw-only[$scene]", ms)
        mainClock.autoAdvance = true
        runBlocking { shutdown(g) }
    }

    @Test fun probe() {
        org.junit.Assume.assumeTrue(System.getenv("OMANOTE_PROBE") != null)
        for (scene in listOf("none", "aurora")) {
            idleRun(scene)
            foldRun(scene)
            pageRun(scene)
        }
    }
}

