package com.iambishistha.omanote.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.platform.AnchoredMenu
import com.iambishistha.omanote.platform.OverlayArea
import com.iambishistha.omanote.platform.PointerAnchor
import com.iambishistha.omanote.platform.WindowLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** omanote's menus and dialogs stay in omanote's pane when a page is open beside it. */
class OverlayPaneTest {
    private fun render(content: @Composable () -> Unit) {
        val scene = ImageComposeScene(1200, 800, Density(1f)) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(600.dp).fillMaxHeight()) { OverlayArea { content() } }
                Box(Modifier.width(600.dp).fillMaxHeight())
            }
        }
        repeat(6) { i -> scene.render(i * 100_000_000L) }
        scene.close()
    }

    @Test fun aMenuNearThePaneEdgeStaysInsideThePane() {
        var menu: Rect? = null
        PointerAnchor.at = Offset(590f, 100f)
        render {
            AnchoredMenu("Menu", onDismiss = {}, width = 200.dp) {
                Box(Modifier.size(200.dp, 100.dp).onGloballyPositioned { menu = it.boundsInWindow() })
            }
        }
        assertNotNull(menu)
        assertTrue("menu at $menu", menu!!.right <= 600f)
    }

    @Test fun aDialogLayerIsCentredInThePane() {
        var dialog: Rect? = null
        render {
            WindowLayer(onDismissRequest = {}) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(300.dp).onGloballyPositioned { dialog = it.boundsInWindow() })
                }
            }
        }
        assertNotNull(dialog)
        assertEquals(300f, dialog!!.center.x, 1f)
    }

    /** A real press, not a set anchor, places the menu: at the pointer, flipped left at the pane's edge. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun menuAfterClickAt(x: Float, y: Float): Rect? {
        PointerAnchor.at = Offset.Unspecified
        var menu: Rect? = null
        var show by androidx.compose.runtime.mutableStateOf(false)
        val scene = ImageComposeScene(1200, 800, Density(1f)) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(600.dp).fillMaxHeight()) {
                    OverlayArea {
                        Box(Modifier.fillMaxSize().clickable { show = true })
                        if (show) AnchoredMenu("Menu", onDismiss = {}, width = 200.dp) {
                            Box(Modifier.size(200.dp, 100.dp).onGloballyPositioned { menu = it.boundsInWindow() })
                        }
                    }
                }
                Box(Modifier.width(600.dp).fillMaxHeight())
            }
        }
        scene.render(0)
        val at = Offset(x, y)
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at)
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at)
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at)
        repeat(6) { i -> scene.render((i + 1) * 100_000_000L) }
        scene.close()
        return menu
    }

    @Test fun aMenuOpensWhereYouClicked() {
        val menu = menuAfterClickAt(300f, 200f)
        assertNotNull(menu)
        assertEquals(300f, menu!!.left, 1f)
        assertEquals(200f, menu.top, 8f)
    }

    @Test fun aClickNearThePaneEdgeFlipsTheMenuLeft() {
        val menu = menuAfterClickAt(590f, 100f)
        assertNotNull(menu)
        assertEquals(390f, menu!!.left, 1f)
    }

    /** Each pane keeps its own overlays: a dialog opened offscreen (the start-up warm-up) never reaches the window's. */
    @Test fun aSecondPanesDialogStaysOutOfTheFirst() {
        val window = com.iambishistha.omanote.platform.OverlayStack()
        val other = com.iambishistha.omanote.platform.OverlayStack()
        var shown: Rect? = null
        val scene = ImageComposeScene(600, 800, Density(1f)) {
            OverlayArea(window) {}
            Box(Modifier.size(1.dp)) {
                OverlayArea(other) {
                    WindowLayer(onDismissRequest = {}) { Box(Modifier.size(100.dp).onGloballyPositioned { shown = it.boundsInWindow() }) }
                }
            }
        }
        repeat(4) { i -> scene.render(i * 100_000_000L) }
        assertTrue("the other pane has its dialog", other.layerOpen())
        assertTrue("the window has none", !window.layerOpen())
        scene.close()
    }
}
