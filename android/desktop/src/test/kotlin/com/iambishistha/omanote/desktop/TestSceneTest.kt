package com.iambishistha.omanote.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Collections

class TestSceneTest {
    @Test fun effectsRunWhereTheSceneIsDrawn() {
        val threads = Collections.synchronizedSet(mutableSetOf<Thread>())
        val scene = TestScene(100, 100, Density(1f)) { LaunchedEffect(Unit) { repeat(5) { delay(10); threads += Thread.currentThread() } } }
        repeat(20) { scene.render(it * 16_000_000L); Thread.sleep(10) }
        scene.close()
        var swing: Thread? = null
        javax.swing.SwingUtilities.invokeAndWait { swing = Thread.currentThread() }
        assertEquals(setOf(swing), threads)
    }

    /** Compose tidies its list of what's where on a timer of its own; during a draw, that broke the draw. */
    @Test fun composesOwnTimerRunsWhereTheSceneIsDrawn() {
        val drew = Collections.synchronizedSet(mutableSetOf<Thread>())
        val tidied = Collections.synchronizedSet(mutableSetOf<Thread>())
        val scene = TestScene(100, 100, Density(1f)) {
            Box(Modifier.size(20.dp).drawBehind { drew += Thread.currentThread() }.onLayoutRectChanged(throttleMillis = 0, debounceMillis = 20) { tidied += Thread.currentThread() })
        }
        scene.render(0)
        repeat(100) { if (tidied.isEmpty()) Thread.sleep(10) }
        scene.close()
        assertEquals(1, drew.size)
        assertEquals(drew, tidied)
    }
}
