package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.canvas.CaptureSlip
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The write bar is a button: a text cursor in it would say typing works before it's clicked. */
class CaptureSlipTest {
    @get:Rule val rule = createComposeRule()

    @Test fun nothingInItLooksLikeATextCursor() {
        rule.mainClock.autoAdvance = false
        rule.setContent { OmanoteTheme(dark = true) { Box(Modifier.width(600.dp)) { CaptureSlip("What's on your mind?", onOpen = {}, greeting = "Good evening") } } }
        rule.mainClock.advanceTimeBy(100)
        val shot = rule.onNodeWithContentDescription("Write it down").captureToImage().toPixelMap()
        // The cursor was the bar's only green: the words, the + and the edge are all neutral.
        val green = (0 until shot.height).sumOf { y -> (0 until shot.width).count { x -> shot[x, y].let { it.green > it.red + 0.15f && it.green > it.blue + 0.15f } } }
        assertEquals(0, green)
    }
}
