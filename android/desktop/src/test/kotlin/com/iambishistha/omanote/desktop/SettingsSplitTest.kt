package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.ui.shell.LocalContentMaxWidth
import com.iambishistha.omanote.ui.shell.LocalSideNav
import com.iambishistha.omanote.ui.shell.Route
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Settings lays out like an open folder: the groups where the folders are, the chosen one in the wide card beside them. */
class SettingsSplitTest {
    @get:Rule val rule = createComposeRule()
    private val graph = desktopGraph(Files.createTempDirectory("omanote").toFile()).also { g ->
        runBlocking { g.userSettings.update { it.copy(onboardingCompleted = true) } }
    }

    @After fun close() = runBlocking { shutdown(graph) }

    private fun show(width: Int) {
        rule.setContent {
            CompositionLocalProvider(LocalSideNav provides true, LocalContentMaxWidth provides 720.dp) {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 760.dp)) { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Settings) }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Settings groups").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun bounds(description: String): Rect = rule.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot

    @Test fun aWideWindowGivesTheChosenGroupTheRoomOfAnOpenFolder() {
        show(1700)
        val list = bounds("Settings groups")
        val card = bounds("Settings details")
        assertEquals("the folder list's width", 280f, list.width, 1f)
        assertEquals("the open folder's width", 1120f - 32f - 280f - 16f, card.width, 1f)
        assertEquals("16 apart", 16f, card.left - list.right, 1f)
    }

    @Test fun aNarrowerWindowKeepsBothSidesReadable() {
        show(900) // 660 beside the sidebar
        assertTrue(bounds("Settings groups").width in 176f..200f)
        assertTrue(bounds("Settings details").width >= 400f)
    }

    @Test fun choosingAGroupShowsItInTheSamePlace() {
        show(1700)
        val before = bounds("Settings details")
        rule.onNodeWithText("Links").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Link style").assertExists()
        assertEquals(before, bounds("Settings details"))
    }

    /** The owner saw a flat grey slab on Northern lights. Pictures of every scene go to build/screenshots-settings. */
    @Test fun overAPaintingTheCardIsFrosted() {
        show(1700)
        for (dark in listOf(false, true)) for (scene in com.iambishistha.omanote.ui.scene.SCENES.map { it.id } + "none") {
            runBlocking { graph.userSettings.update { it.copy(themeMode = if (dark) "dark" else "light", backgroundScene = scene) } }
            rule.waitForIdle(); Thread.sleep(700); rule.waitForIdle()
            val picture = rule.onRoot().captureToImage()
            java.io.File("build/screenshots-settings").apply { mkdirs() }.resolve("$scene-${if (dark) "dark" else "light"}.png")
                .writeBytes(org.jetbrains.skia.Image.makeFromBitmap(picture.asSkiaBitmap()).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes)
            if (scene == "aurora" && !dark) {
                val card = bounds("Settings details")
                val pixels = picture.toPixelMap()
                val spots = listOf(0.7f, 0.8f, 0.95f).map { pixels[(card.left + card.width * 0.5f).toInt(), (card.top + card.height * it).toInt()] }
                assertTrue("the painting's blue shows through: $spots", spots.any { it.blue - it.red > 0.02f })
            }
        }
    }
}
