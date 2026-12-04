package com.iambishistha.omanote.ui.canvas

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.theme.BrandCta
import com.iambishistha.omanote.ui.theme.Motion

/**
 * Bringing one item of the day into view (a search result opened on its canvas): the item
 * reports where it sits in the canvas's scrolled content, the canvas glides there, and the item
 * glows briefly so the eye finds it.
 */
class CanvasReveal {
    /** The item being looked for. */
    var target by mutableStateOf<String?>(null)
    /** The item glowing now. */
    var glowing by mutableStateOf<String?>(null)
    /** Where each item was last laid out (a plain map: kept current without recomposing). */
    val anchors = HashMap<String, LayoutCoordinates>()
    /** The canvas's scrolled content, which positions are measured in. */
    var content: LayoutCoordinates? = null

    /** Where [id] sits from the top of the canvas's content, or null if it isn't on the canvas. */
    fun positionOf(id: String): Float? {
        val root = content?.takeIf { it.isAttached } ?: return null
        val at = anchors[id]?.takeIf { it.isAttached } ?: return null
        return root.localPositionOf(at, Offset.Zero).y
    }
}

val LocalCanvasReveal = staticCompositionLocalOf<CanvasReveal?> { null }

/** Marks a canvas item as one a search can bring into view, and draws its brief glow. */
@Composable
fun Modifier.revealAnchor(id: String): Modifier {
    val reveal = LocalCanvasReveal.current ?: return this
    val glow by animateFloatAsState(if (reveal.glowing == id) 1f else 0f, tween(Motion.SLOW, easing = Motion.EaseOut), label = "reveal-glow")
    return this
        .onGloballyPositioned { coords -> reveal.anchors[id] = coords }
        .drawBehind {
            if (glow <= 0.01f) return@drawBehind
            val pad = 6.dp.toPx()
            drawRoundRect(
                BrandCta.copy(alpha = 0.14f * glow),
                topLeft = Offset(-pad, -pad),
                size = Size(size.width + pad * 2, size.height + pad * 2),
                cornerRadius = CornerRadius(12.dp.toPx()),
            )
        }
}
