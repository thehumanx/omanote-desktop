package com.iambishistha.omanote.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Scrolling content dissolves at its top and bottom edges with a progressive blur, the ramp
 * iambishistha.com's ProgressiveBlur uses: toward each edge the content steps through five blurs
 * (0.5, 1, 2, 4, 8dp, each double the last), so the blur only ever grows toward the edge and never
 * starts at a visible line, while the content fades out to clear. Unlike the site, which blurs
 * whatever is behind its overlay and washes it with the page colour, only the content does this;
 * the scene behind stays sharp. Blur needs Android 12+ and the "Blur at the edges" setting
 * ([LocalEdgeBlur]); otherwise it's the fade alone.
 *
 * [top] and [bottom] are the depths of the two bands. [bottomInset] lifts the bottom band off the
 * edge: below it nothing draws (it ends halfway down the floating pill, so rows slip under the
 * pill rather than showing beneath it). [topReach] and [bottomReach] (0..1, read at draw time)
 * scale each band, so content at rest against an edge (the heading, the last row) is never faded:
 * the band grows in only while there's more to scroll that way.
 */
@Composable
fun Modifier.edgeDissolve(top: Dp, bottom: Dp, bottomInset: Dp = 0.dp, topReach: () -> Float = { 1f }, bottomReach: () -> Float = { 1f }): Modifier {
    val content = rememberGraphicsLayer()
    val blurred = List(BLURS.size) { rememberGraphicsLayer() }
    val blurs = LocalEdgeBlur.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return drawWithContent {
        val h = size.height
        val w = size.width
        val end = h - bottomInset.toPx().coerceIn(0f, h / 3f)
        val t = (top.toPx() * topReach().coerceIn(0f, 1f)).coerceAtMost(h / 3f)
        val b = (bottom.toPx() * bottomReach().coerceIn(0f, 1f)).coerceAtMost(h / 3f)
        if (!blurs) {
            // The fade alone: the content once into one layer, and the bands cut from it by two
            // gradients (the same linear fade as [band] draws with one copy), instead of the
            // content replayed three times through three layers.
            drawIntoCanvas { canvas ->
                canvas.saveLayer(Rect(0f, 0f, w, h), Paint())
                this@drawWithContent.drawContent()
                if (t > 0f) drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = t), size = Size(w, t), blendMode = BlendMode.DstIn)
                if (b > 0f) drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = end - b, endY = end), topLeft = Offset(0f, end - b), size = Size(w, b), blendMode = BlendMode.DstIn)
                if (end < h) drawRect(Color.Transparent, topLeft = Offset(0f, end), size = Size(w, h - end), blendMode = BlendMode.DstIn)
                canvas.restore()
            }
            return@drawWithContent
        }
        content.record { this@drawWithContent.drawContent() }
        // The middle draws as it is.
        clipRect(0f, t, w, end - b) { drawLayer(content) }
        // Copy 0 is the sharp content, copies 1..5 the blurred ones.
        val copies = if (blurs) {
            BLURS.forEachIndexed { i, sigma ->
                val r = blurRadius(sigma.toPx())
                blurred[i].renderEffect = BlurEffect(r, r, TileMode.Decal)
                blurred[i].record { drawLayer(content) }
            }
            listOf(content) + blurred
        } else listOf(content)
        band(Rect(0f, 0f, w, t), fromEdgeDown = true, copies)
        band(Rect(0f, end - b, w, end), fromEdgeDown = false, copies)
    }
}

/** The site's five blurs (CSS blur() takes a standard deviation), smallest first. */
private val BLURS = listOf(0.5.dp, 1.dp, 2.dp, 4.dp, 8.dp)

/** Android's blur radius for a standard deviation: the platform turns a radius r into sigma 0.57735·r + 0.5. */
private fun blurRadius(sigma: Float): Float = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0.01f)

/** Stops per mask: enough that the piecewise ramps come out as drawn. */
private const val STOPS = 41

/**
 * How visible copy [k] of [n] is at [e], the distance into the band from its edge (0) to its inner
 * end (1). The content fades evenly to clear at the edge; within that, the blur level climbs from
 * sharp at the inner end to the heaviest blur at the edge, two neighbouring copies crossfading at a
 * time. A copy draws over the one below it, so the lower one's alpha is raised to keep the blend
 * ((1 - f) lower, f upper) at the fade's total.
 */
internal fun copyAlpha(k: Int, n: Int, e: Float): Float {
    val fade = e.coerceIn(0f, 1f)
    if (n == 1) return if (k == 0) fade else 0f
    val level = (1f - fade) * (n - 1)
    val lower = level.toInt().coerceAtMost(n - 2)
    val f = level - lower
    val upper = f * fade
    return when (k) {
        lower + 1 -> upper
        lower -> if (upper >= 1f) 0f else (1f - f) * fade / (1f - upper)
        else -> 0f
    }
}

private fun DrawScope.band(rect: Rect, fromEdgeDown: Boolean, copies: List<GraphicsLayer>) {
    if (rect.height <= 0f) return
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        copies.forEachIndexed { k, layer ->
            val stops = (0 until STOPS).map { s ->
                val e = s / (STOPS - 1f)
                (if (fromEdgeDown) e else 1f - e) to Color.Black.copy(alpha = copyAlpha(k, copies.size, e))
            }
            if (stops.all { it.second.alpha == 0f }) return@forEachIndexed
            val mask = Brush.verticalGradient(*stops.sortedBy { it.first }.toTypedArray(), startY = rect.top, endY = rect.bottom)
            masked(rect, mask) { drawLayer(layer) }
        }
    }
}

/** The "Blur at the edges" setting: off, the bands only fade. */
val LocalEdgeBlur = staticCompositionLocalOf { true }

/** Draws [block] into its own layer, then keeps only what [mask] lets through. */
private fun DrawScope.masked(rect: Rect, mask: Brush, block: DrawScope.() -> Unit) {
    drawIntoCanvas { canvas ->
        canvas.saveLayer(rect, Paint())
        block()
        drawRect(mask, topLeft = Offset(rect.left, rect.top), size = rect.size, blendMode = BlendMode.DstIn)
        canvas.restore()
    }
}
