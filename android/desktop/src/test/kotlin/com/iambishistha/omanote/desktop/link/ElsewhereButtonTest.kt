package com.iambishistha.omanote.desktop.link

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.data.sync.Recopy
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.platform.OverlayArea
import com.iambishistha.omanote.platform.OverlayStack
import com.iambishistha.omanote.system.sync.LinkIn
import com.iambishistha.omanote.system.sync.SyncHost
import com.iambishistha.omanote.ui.links.OpenElsewhere
import com.iambishistha.omanote.ui.links.openLinksIn
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The link bar's "Open on" a paired device. */
class ElsewhereButtonTest {
    @get:Rule val rule = createComposeRule()

    private class Host(vararg names: String) : SyncHost {
        override val status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
        override val connected = MutableStateFlow(names.toSet())
        override val takesLinks = MutableStateFlow(names.toSet())
        override val peers = MutableStateFlow(names.map { PeerEntity(it, it, it, ByteArray(0), pairedAt = 1) })
        override val linksIn = flowOf(LinkIn("Pixel", "https://example.com"))
        val sent = mutableListOf<Pair<String, String>>()
        override suspend fun openLink(peerId: String, url: String): Boolean { sent += peerId to url; return true }
        override suspend fun pairing(): Pairing = error("unused")
        override fun localAddress(): String? = null
        override fun start() = Unit
        override fun stop() = Unit
        override fun restart() = Unit
        override fun choose(peerId: String, recopy: Recopy) = Unit
        override fun unpair(peerId: String) = Unit
    }

    private fun show(host: Host) = rule.setContent { OmanoteTheme { OverlayArea(OverlayStack()) { ElsewhereButton(OpenElsewhere(host), "https://example.com/a") } } }

    @Test fun oneDeviceGetsItAtOnceAndTheButtonSaysSo() {
        val host = Host("Pixel"); show(host)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Open on Pixel").performClick()
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithContentDescription("Sent to Pixel").assertExists()
        assertEquals(listOf("Pixel" to "https://example.com/a"), host.sent)
        rule.mainClock.advanceTimeBy(3_000)
        rule.onNodeWithContentDescription("Open on Pixel").assertExists()
    }

    @Test fun severalDevicesAreAskedAbout() {
        val host = Host("Pixel", "Tablet"); show(host)
        rule.onNodeWithContentDescription("Open on another device").performClick()
        rule.onNodeWithText("Tablet").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Tablet"), host.sent.map { it.first })
    }

    @Test fun oneThatIsAwayOrOlderSaysWhatToDo() {
        val host = Host("Pixel").apply { takesLinks.value = emptySet() }; show(host)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Open on Pixel").performClick(); rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithContentDescription("Update omanote there first").assertExists()
        host.connected.value = emptySet(); rule.mainClock.advanceTimeBy(5_000)
        rule.onNodeWithContentDescription("Open on Pixel").performClick(); rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithContentDescription("omanote isn't open there").assertExists()
        assertTrue(host.sent.isEmpty())
    }

    @Test fun nothingShowsUntilADeviceIsPaired() {
        show(Host())
        assertTrue(rule.onAllNodesWithContentDescription("Open on", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test fun oneThatArrivesOpensAndSaysWhoSentIt() = runBlocking {
        val opened = mutableListOf<String>(); val toasts = ToastQueue()
        openLinksIn(Host(), toasts) { opened += it }
        assertEquals(listOf("https://example.com"), opened)
        assertEquals("Opened from" to "Pixel", toasts.toasts.value.single().let { it.title to it.highlight })
    }
}
