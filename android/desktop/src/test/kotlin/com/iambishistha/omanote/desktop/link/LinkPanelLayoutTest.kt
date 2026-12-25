package com.iambishistha.omanote.desktop.link

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.iambishistha.omanote.platform.DesktopBackDispatcher
import com.iambishistha.omanote.platform.LocalDesktopBack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkPanelLayoutTest {
    private var app: Rect? = null
    private var page: Rect? = null

    private fun layout(width: Int, panel: LinkPanelState, back: DesktopBackDispatcher = DesktopBackDispatcher(), extra: @androidx.compose.runtime.Composable () -> Unit = {}): ImageComposeScene =
        ImageComposeScene(width, 800, Density(1f)) {
            CompositionLocalProvider(LocalDesktopBack provides back) {
                DesktopWindowContent(
                    panel,
                    app = { Box(Modifier.fillMaxSize().onGloballyPositioned { app = it.boundsInWindow() }); extra() },
                    page = { _, m -> Box(m.fillMaxSize().onGloballyPositioned { page = it.boundsInWindow() }) },
                )
            }
        }

    /** Frames over [ms] milliseconds of the scene's clock, from [from]. */
    private fun ImageComposeScene.run(from: Long = 0, ms: Long = 1_000): Long {
        var t = from
        while (t <= from + ms * 1_000_000) { render(t); t += 16_000_000 }
        return t
    }

    /** A resize that takes omanote's side below its sidebar's width keeps the page (a new one reloads it). */
    @Test fun resizingPastTheSidebarsWidthKeepsThePage() {
        val panel = LinkPanelState().apply { open("https://example.com") }
        var built = 0
        val s = ImageComposeScene(1400, 800, Density(1f)) {
            DesktopWindowContent(panel, app = {}, page = { _, m ->
                androidx.compose.runtime.remember { built++ }
                Box(m.fillMaxSize())
            })
        }
        var t = s.run()
        assertEquals(1, built)
        panel.drag(0.6f) // omanote's side 560, under the sidebar's 760
        t = s.run(from = t, ms = 100)
        panel.drag(0.4f)
        s.run(from = t, ms = 100)
        assertEquals(1, built)
        s.close()
    }

    @Test fun noLinkMeansNoPanel() {
        val s = layout(1400, LinkPanelState())
        s.run()
        assertNull(page)
        assertEquals(1400f, app!!.width, 0.5f)
        s.close()
    }

    @Test fun aLinkOpensThePanelBesideOmanote() {
        val panel = LinkPanelState()
        val s = layout(1400, panel)
        val t = s.run(ms = 50)
        panel.open("https://example.com")
        s.run(from = t)
        assertEquals(620f, page!!.width, 1f) // 45% of 1400, less the frame's 8 on the window's edge and the card's 1dp edge each side
        assertEquals(770f, app!!.width, 1f)
        assertTrue(app!!.right <= page!!.left + 0.5f)
        s.close()
    }

    @Test fun theNarrowestPanelIs420() {
        val panel = LinkPanelState().apply { open("https://example.com") }
        val s = layout(920, panel)
        s.run()
        assertEquals(420f, page!!.width, 1f)
        assertEquals(500f, app!!.width, 1f)
        s.close()
    }

    @Test fun aNarrowWindowGivesThePageTheWholeWidth() {
        val panel = LinkPanelState().apply { open("https://example.com") }
        val s = layout(860, panel)
        s.run()
        assertEquals(860f, page!!.width, 1f)
        assertEquals(0f, page!!.left, 0.5f)
        s.close()
    }

    @Test fun closingRemovesThePageAfterItSlidesOut() {
        val panel = LinkPanelState().apply { open("https://example.com") }
        val s = layout(1400, panel)
        val t = s.run()
        panel.close()
        page = null
        s.run(from = t)
        assertEquals(1400f, app!!.width, 0.5f)
        s.close()
    }

    @Test fun escapeClosesOmanotesLayerBeforeThePage() {
        val panel = LinkPanelState().apply { open("https://example.com") }
        val back = DesktopBackDispatcher()
        var layerOpen by androidx.compose.runtime.mutableStateOf(true)
        val s = layout(1400, panel, back) { BackHandler(enabled = layerOpen) { layerOpen = false } }
        var t = s.run()
        assertTrue(escape(back, panel) { layerOpen })
        t = s.run(from = t, ms = 100)
        assertFalse(layerOpen)
        assertEquals("https://example.com", panel.url)
        assertTrue(escape(back, panel) { layerOpen })
        assertNull(panel.url)
        assertFalse(escape(back, panel) { layerOpen })
        s.close()
    }

    /** Going back a screen in omanote is not a layer: Esc closes the page first. */
    @Test fun escapeClosesThePageBeforeGoingBackAScreen() {
        val panel = LinkPanelState().apply { open("https://example.com") }
        val back = DesktopBackDispatcher()
        var wentBack = false
        val s = layout(1400, panel, back) { BackHandler(enabled = true) { wentBack = true } }
        s.run()
        assertTrue(escape(back, panel) { false })
        assertNull(panel.url)
        assertFalse(wentBack)
        assertTrue(escape(back, panel) { false })
        assertTrue(wentBack)
        s.close()
    }

    /** Dragged, each side keeps at least 30% of the window, and never less than its own minimum. */
    @Test fun aDraggedWidthStaysWithinBothSidesLimits() {
        assertEquals(420f, panelWidth(1280.dp, 0.1f).value, 0.5f) // the page's 420 beats 30% (384)
        assertEquals(800f, panelWidth(1280.dp, 0.9f).value, 0.5f) // omanote keeps 480
        assertEquals(768f, panelWidth(2560.dp, 0.1f).value, 0.5f) // 30% beats 420
        assertEquals(1792f, panelWidth(2560.dp, 0.9f).value, 0.5f) // omanote keeps 30%
        assertEquals(640f, panelWidth(1280.dp, 0.5f).value, 0.5f)
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun ImageComposeScene.mouse(type: androidx.compose.ui.input.pointer.PointerEventType, x: Float, pressed: Boolean) =
        sendPointerEvent(
            type, androidx.compose.ui.geometry.Offset(x, 400f),
            buttons = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = pressed),
            button = if (type == androidx.compose.ui.input.pointer.PointerEventType.Move) null else androidx.compose.ui.input.pointer.PointerButton.Primary,
            type = androidx.compose.ui.input.pointer.PointerType.Mouse,
        )

    /** The line between omanote and the page is a handle: dragging it sets the page's share, which is kept. */
    @Test fun draggingTheDividerResizesBothSides() {
        var kept = -1f
        val panel = LinkPanelState(onShare = { kept = it })
        val s = layout(1400, panel)
        var t = s.run(ms = 50)
        panel.open("https://example.com")
        t = s.run(from = t)
        val edge = app!!.width // 770
        val P = androidx.compose.ui.input.pointer.PointerEventType
        s.mouse(P.Move, edge - 2f, false)
        s.mouse(P.Press, edge - 2f, true)
        for (x in listOf(740f, 700f, 650f, 600f)) { s.mouse(P.Move, x - 2f, true); s.render(t); t += 16_000_000 }
        s.mouse(P.Release, 598f, false)
        t = s.run(from = t, ms = 100)
        assertEquals(800f, page!!.width, 2f)
        assertEquals(600f, app!!.width, 2f)
        assertEquals(800f / 1400f, kept, 0.01f)
        s.close()
    }

    /** A double-click on the line puts the split back to the page's 45%. */
    @Test fun doubleClickingTheDividerResetsIt() {
        val panel = LinkPanelState(share = 0.6f)
        val s = layout(1400, panel)
        var t = s.run(ms = 50)
        panel.open("https://example.com")
        t = s.run(from = t)
        val edge = app!!.width
        val P = androidx.compose.ui.input.pointer.PointerEventType
        repeat(2) { s.mouse(P.Press, edge - 2f, true); s.mouse(P.Release, edge - 2f, false); s.render(t); t += 50_000_000 }
        s.run(from = t, ms = 200)
        assertEquals(0.45f, panel.share, 0.001f)
        assertEquals(622f, page!!.width, 2f)
        s.close()
    }
}
