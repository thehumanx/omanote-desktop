package com.iambishistha.omanote.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.scene.PREVIEW_OPTIONS
import com.iambishistha.omanote.ui.shell.FOLD_DISC_TOP
import com.iambishistha.omanote.ui.shell.FoldHandle
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The sidebar's fold button is findable on every background: its edge stands off the window, its arrow off the button. */
class FoldHandleContrastTest {
    @get:Rule val rule = createComposeRule()

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun itStandsOutOnEveryBackground() {
        var look by mutableStateOf("none" to false)
        rule.setContent {
            val (scene, dark) = look
            OmanoteTheme(dark = dark, scene = scene != "none", sceneId = scene) {
                Box(Modifier.size(100.dp).testTag("window").background(LocalBaseColors.current.canvas)) { FoldHandle(50.dp, folded = true, visible = true, onToggle = {}) }
            }
        }
        val failures = mutableListOf<String>()
        for ((scene, _) in PREVIEW_OPTIONS) for (dark in listOf(false, true)) {
            look = scene to dark
            rule.waitForIdle()
            val shot = rule.onNodeWithTag("window").captureToImage().toPixelMap()
            val y = FOLD_DISC_TOP.value.toInt() + 12
            val window = shot[5, 5]
            val edge = (36..41).maxOf { contrast(shot[it, y], window) }
            val fill = shot[42, y]
            val arrow = (44..56).maxOf { contrast(shot[it, y], fill) }
            if (edge < 3f || arrow < 4.5f) failures += "$scene ${if (dark) "dark" else "light"}: edge %.1f, arrow %.1f".format(edge, arrow)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
