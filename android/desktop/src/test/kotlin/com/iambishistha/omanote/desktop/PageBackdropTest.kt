package com.iambishistha.omanote.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.shell.PageLayer
import com.iambishistha.omanote.ui.shell.Route
import org.junit.Assert.assertTrue
import org.junit.Test

/** A page rises over a background that stays still: only the page's own content moves. */
class PageBackdropTest {
    @Test fun theBackgroundStaysPutWhileThePageRises() {
        var page by mutableStateOf<Route.Page?>(null)
        val scene = ImageComposeScene(400, 700, Density(1f)) {
            PageLayer(
                page,
                beneath = { Box(Modifier.fillMaxSize().background(Color.Red)) },
                backdrop = { Column(Modifier.fillMaxSize()) { Box(Modifier.fillMaxWidth().height(10.dp).background(Color.Green)) } },
            ) { Box(Modifier.fillMaxSize()) }
        }
        scene.render(0L)
        page = Route.Page("p")
        for (t in listOf(16L, 33L, 50L, 66L, 83L)) scene.render(t * 1_000_000L)
        // Mid-rise: the page's content is still well below its place, but its backdrop's top edge is at the top.
        val pixel = org.jetbrains.skia.Bitmap.makeFromImage(scene.render(120_000_000L)).getColor(200, 5)
        scene.close()
        val green = (pixel shr 8) and 0xFF
        assertTrue("the backdrop's top edge is at the window's top (green $green)", green > 40)
    }
}
