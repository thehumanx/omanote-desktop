package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import java.awt.event.InputEvent
import java.awt.event.MouseWheelEvent
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Drag to scroll, for touchscreens (the owner's laptop). On Linux a finger reaches the app as a
 * mouse (XWayland), and Compose for Desktop never scrolls lists or pagers by a mouse drag. Here a
 * press-and-drag that nothing on screen takes for itself (text selection, a slider, a swipe row
 * all do) becomes wheel scrolling under the finger, sized so the content follows the finger; the
 * tap it started is cancelled, as a touch scroll does on the phone.
 */
@Composable
fun TouchDragToScroll(window: ComposeWindow, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().pointerInput(window) {
            awaitPointerEventScope {
                var last: Offset? = null
                var origin = Offset.Zero
                var scrolling = false
                while (true) {
                    // Initial pass: once this drag is a scroll, its moves are consumed before the
                    // children see them, so the press doesn't end as a tap.
                    val early = awaitPointerEvent(PointerEventPass.Initial)
                    val change = early.changes.firstOrNull()
                    if (change == null || change.type != PointerType.Mouse) continue
                    // Where a menu opened by this press (right-click, a button) should appear.
                    if (early.type == PointerEventType.Press) com.iambishistha.omanote.platform.PointerAnchor.at = change.position
                    if (scrolling && early.type == PointerEventType.Move) change.consume()
                    // Final pass: after the children, so one that took the drag keeps it.
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val c = event.changes.firstOrNull() ?: continue
                    when (event.type) {
                        PointerEventType.Press -> { origin = c.position; last = c.position; scrolling = false }
                        PointerEventType.Release -> { last = null; scrolling = false }
                        PointerEventType.Move -> {
                            val from = last ?: continue
                            if (!c.pressed) { last = null; continue }
                            if (!scrolling) {
                                // A child that consumed the move (selection, slider, swipe) owns this drag.
                                if (c.isConsumed) { last = null; continue }
                                if ((c.position - origin).getDistance() < viewConfiguration.touchSlop) continue
                                scrolling = true
                            }
                            wheel(window, c.position, c.position - from)
                            last = c.position
                        }
                        else -> Unit
                    }
                }
            }
        },
    ) { content() }
}

/**
 * Sends [delta] (px, as the finger moved) as a wheel event at [at]. Compose on Linux scrolls a
 * wheel step by sqrt(viewport) px, so a step of 1/sqrt(window) moves full-height content by
 * about a pixel; sideways goes with Shift, as a sideways wheel does.
 */
private fun wheel(window: ComposeWindow, at: Offset, delta: Offset) {
    val scale = window.graphicsConfiguration.defaultTransform.scaleX
    val root = window.contentPane
    val x = (at.x / scale).toInt()
    val y = (at.y / scale).toInt()
    val target = SwingUtilities.getDeepestComponentAt(root, x, y) ?: root
    val point = SwingUtilities.convertPoint(root, x, y, target)
    val sideways = abs(delta.x) > abs(delta.y)
    val px = if (sideways) delta.x else delta.y
    val size = if (sideways) window.width * scale else window.height * scale
    val steps = -px / sqrt(size.coerceAtLeast(1.0)).toFloat()
    if (steps == 0f) return
    target.dispatchEvent(
        MouseWheelEvent(
            target, MouseWheelEvent.MOUSE_WHEEL, System.currentTimeMillis(),
            if (sideways) InputEvent.SHIFT_DOWN_MASK else 0,
            point.x, point.y, point.x + target.locationOnScreen.x, point.y + target.locationOnScreen.y,
            0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1,
            if (steps > 0) 1 else -1, steps.toDouble(),
        ),
    )
}
