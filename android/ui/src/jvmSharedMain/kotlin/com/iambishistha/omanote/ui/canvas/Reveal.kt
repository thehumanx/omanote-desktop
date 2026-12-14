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
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.theme.BrandCta
import com.iambishistha.omanote.ui.theme.Motion

/**
 * Bringing one item of the day into view (a search result opened on its canvas): the item
 * is found among the canvas's rows, the canvas glides there, and the item glows briefly so the eye
 * finds it.
 */
class CanvasReveal {
    /** The item being looked for. */
    var target by mutableStateOf<String?>(null)
    /** The item glowing now. */
    var glowing by mutableStateOf<String?>(null)
}

val LocalCanvasReveal = staticCompositionLocalOf<CanvasReveal?> { null }

/** Marks a canvas item as one a search can bring into view, and draws its brief glow. */
@Composable
fun Modifier.revealAnchor(id: String): Modifier {
    val reveal = LocalCanvasReveal.current ?: return this
    val glow by animateFloatAsState(if (reveal.glowing == id) 1f else 0f, tween(Motion.SLOW, easing = Motion.EaseOut), label = "reveal-glow")
    return this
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
