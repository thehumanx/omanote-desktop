package com.iambishistha.omanote.desktop.link

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.desktop.DesktopHost
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.desktop.shutdown
import com.iambishistha.omanote.ui.shell.Route
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** The desktop app's links: web links to the panel beside omanote, the rest (or all, with the setting off) to the system. */
class DesktopLinksTest {
    @get:Rule val rule = createComposeRule()
    private val graph = desktopGraph(Files.createTempDirectory("omanote").toFile())

    @After fun close() = runBlocking { shutdown(graph) }

    @Test fun webLinksOpenInThePanelAndMailGoesToTheSystem() {
        val panel = LinkPanelState()
        val system = mutableListOf<String>()
        val host = DesktopHost(graph, panel = panel, webViewAvailable = { true }, system = { system += it })
        host.uriHandler.openUri("https://example.com/a")
        host.uriHandler.openUri("mailto:sam@example.com")
        assertEquals("https://example.com/a", panel.url)
        assertEquals(listOf("mailto:sam@example.com"), system)
    }

    @Test fun withTheSettingOffLinksGoToTheBrowser() {
        runBlocking { graph.userSettings.update { it.copy(openLinksInApp = false) } }
        val panel = LinkPanelState()
        val system = mutableListOf<String>()
        DesktopHost(graph, panel = panel, webViewAvailable = { true }, system = { system += it }).uriHandler.openUri("https://example.com/a")
        assertNull(panel.url)
        assertEquals(listOf("https://example.com/a"), system)
    }

    @Test fun openLinksInAppShowsOnDesktop() {
        runBlocking { graph.userSettings.update { it.copy(onboardingCompleted = true) } }
        rule.setContent { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Settings) }
        // A wide window lists Settings' groups beside the one shown: Links is chosen from them.
        if (rule.onAllNodesWithContentDescription("Settings groups").fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithText("Links").performClick()
        rule.onNodeWithText("Open links in app").performScrollTo()
        rule.onNodeWithText("Web links open in a panel beside your canvas", substring = true).performScrollTo()
    }
}
