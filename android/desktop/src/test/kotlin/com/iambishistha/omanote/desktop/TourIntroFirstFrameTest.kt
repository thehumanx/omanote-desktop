package com.iambishistha.omanote.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import com.iambishistha.omanote.ui.tour.LocalTourBackdrop
import com.iambishistha.omanote.ui.tour.TourHost
import com.iambishistha.omanote.ui.tour.TourRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Test

/**
 * Onboarding hands over to the tour's intro, both on the same scene. The intro is drawn over the
 * practice canvas, which must never show through, not even on its first frame: it read as the app
 * jumping to the canvas and back.
 */
class TourIntroFirstFrameTest {
    @Test fun theIntroCoversTheCanvasFromItsFirstFrame() {
        val runner = TourRunner().apply { start() }
        val scene = ImageComposeScene(400, 700, Density(1f)) {
            OmanoteTheme(dark = true) {
                CompositionLocalProvider(LocalTourBackdrop provides { Box(Modifier.fillMaxSize().background(Color.Blue)) }) {
                    TourHost(runner, onLeave = {}) { Box(Modifier.fillMaxSize().background(Color.Red)) }
                }
            }
        }
        val pixel = org.jetbrains.skia.Bitmap.makeFromImage(scene.render(0L)).getColor(200, 20)
        scene.close()
        // The top of the window, above the card's words: only the scene, no canvas.
        assertNotEquals("the canvas shows through the intro", 0xFFFF0000.toInt(), pixel)
    }
}

/** Skip on the intro: its scene stays over the canvas for the first frame, then fades away. */
class TourCardExitTest {
    @Test fun theCanvasEasesInFromUnderTheCard() {
        var pending by androidx.compose.runtime.mutableStateOf(false)
        val scene = ImageComposeScene(400, 700, Density(1f)) {
            OmanoteTheme(dark = true) {
                CompositionLocalProvider(LocalTourBackdrop provides { Box(Modifier.fillMaxSize().background(Color.Blue)) }) {
                    // As in the app: the canvas and the fade are first composed together, the moment Skip lands.
                    if (pending) {
                        Box(Modifier.fillMaxSize().background(Color.Red))
                        com.iambishistha.omanote.ui.tour.TourCardExit(pending, onDone = { pending = false })
                    } else Box(Modifier.fillMaxSize().background(Color.Red))
                }
            }
        }
        fun pixel(t: Long) = org.jetbrains.skia.Bitmap.makeFromImage(scene.render(t)).getColor(200, 20)
        val red = 0xFFFF0000.toInt()
        assertEquals("before Skip: nothing over the canvas", red, pixel(0L))
        pending = true
        assertNotEquals("the frame Skip lands on still shows the card's scene", red, pixel(16_000_000L))
        pixel(100_000_000L); pixel(300_000_000L)
        assertEquals("then the canvas", red, pixel(1_000_000_000L))
        assertTrue("and it is over", !pending)
        scene.close()
    }
}
