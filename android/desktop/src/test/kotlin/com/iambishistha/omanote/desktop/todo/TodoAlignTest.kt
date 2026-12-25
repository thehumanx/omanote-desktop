package com.iambishistha.omanote.desktop.todo

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import com.iambishistha.omanote.ui.todo.TodoRow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * The owner's "the todo circle and its text aren't aligned": on desktop a text with a line height
 * draws its letters 2-3dp below the first baseline it reports, so the circle, set on that baseline,
 * sat high. Measured on the drawn pixels: the circle's middle sits on the letters' middle.
 */
class TodoAlignTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theCircleSitsOnTheMiddleOfTheLetters() {
        rule.setContent {
            OmanoteTheme(dark = true) {
                androidx.compose.foundation.layout.Box(Modifier.width(400.dp)) {
                    TodoRow(Todo(id = "t", title = "TTTT", createdDateKey = "2026-12-22"), "2026-12-22", "2026-12-22", {}, {}, {})
                }
            }
        }
        val bmp = rule.onNode(isRoot()).captureToImage().asSkiaBitmap()
        val mark = rule.onNodeWithContentDescription("Tick todo").getBoundsInRoot()
        val text = rule.onNodeWithText("TTTT", useUnmergedTree = true).getBoundsInRoot()
        fun rows(x0: Int, x1: Int): IntRange {
            var top = -1; var bottom = -1
            for (y in 0 until bmp.height) {
                val lit = (x0 until x1).any { x -> val c = bmp.getColor(x, y); ((c shr 16) and 0xff) + ((c shr 8) and 0xff) + (c and 0xff) > 3 * 60 }
                if (lit) { if (top < 0) top = y; bottom = y }
            }
            return top..bottom
        }
        // The circle: its drawn rows in the middle of the mark's box. The letters: capitals, so their
        // rows run from the cap height to the baseline.
        val circle = rows(mark.left.value.toInt() + 8, mark.left.value.toInt() + 12)
        val caps = rows(text.left.value.toInt(), text.left.value.toInt() + 40)
        val circleMiddle = (circle.first + circle.last) / 2f
        val baseline = caps.last + 1f
        // The rule onFirstLine keeps: the circle's middle 0.31em above the baseline (16sp: 5dp).
        val wanted = baseline - 16f * 0.31f
        assertTrue("circle $circle, letters $caps: circle middle $circleMiddle, wanted $wanted", abs(circleMiddle - wanted) <= 1f)
    }

    @Test fun itDoesInTheTodosEditorToo() = inTheEditor("open")

    @Test fun andInACompletedTodosEditor() = inTheEditor("done")

    private fun inTheEditor(status: String) {
        rule.setContent {
            OmanoteTheme(dark = true) {
                // The editor draws in the window's overlay layer.
                com.iambishistha.omanote.platform.OverlayArea(androidx.compose.runtime.remember { com.iambishistha.omanote.platform.OverlayStack() }) {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize())
                com.iambishistha.omanote.ui.todo.TodoEditorSheet(
                    Todo(id = "t", title = "TTTT", createdDateKey = "2026-12-22", status = status), emptyList(), "2026-12-22",
                    1_798_000_000_000, java.time.ZoneId.of("UTC"), onSave = {}, onToggle = {}, onClose = {},
                )
                }
            }
        }
        rule.waitForIdle()
        val bmp = rule.onAllNodes(isRoot()).let { roots -> roots[roots.fetchSemanticsNodes().indexOfLast { it.size.width > 0 && it.size.height > 0 }] }.captureToImage().asSkiaBitmap()
        val mark = rule.onNodeWithContentDescription("Tick todo").getBoundsInRoot()
        val near = ((mark.top.value + mark.bottom.value) / 2).toInt().let { it - 18..it + 18 }
        fun rows(xs: IntRange): IntRange {
            val lit = near.filter { y -> xs.any { x -> val c = bmp.getColor(x, y); ((c shr 16) and 0xff) + ((c shr 8) and 0xff) + (c and 0xff) > 3 * 72 } }
            return lit.first()..lit.last()
        }
        val title = if (status == "done") rule.onNodeWithText("TTTT", useUnmergedTree = true) else rule.onNodeWithContentDescription("Todo title")
        val left = title.getBoundsInRoot().left.value.toInt()
        val caps = rows(left..left + 9)
        val circleMiddle = (mark.top.value + mark.bottom.value) / 2f
        val wanted = caps.last + 1f - 16f * 0.31f
        assertTrue("letters $caps: circle middle $circleMiddle, wanted $wanted", abs(circleMiddle - wanted) <= 1f)
    }
}
