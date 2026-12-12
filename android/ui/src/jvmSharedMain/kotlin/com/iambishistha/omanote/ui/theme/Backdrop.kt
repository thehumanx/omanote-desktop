package com.iambishistha.omanote.ui.theme

import androidx.compose.ui.graphics.drawscope.clipRect

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * What overlays frost: the app's scene and screen, recorded as they draw (AppShell wraps them in
 * [backdropSource]). Overlays outside that wrapper (sheets, toasts, popups and dialogs in their
 * own windows) draw a blurred copy of the part behind them with [frosted].
 */
class BackdropSource(val layer: GraphicsLayer, val view: Any) {
    var origin by mutableStateOf(Offset.Zero)
}

val LocalBackdrop = staticCompositionLocalOf<BackdropSource?> { null }

/**
 * True while the phone is in battery saver. Frosted glass gives way to fully opaque surfaces then,
 * rather than see-through ones with no blur behind them.
 */
val LocalPowerSave = staticCompositionLocalOf { false }

/** Battery saver, kept current as it's switched on and off. */
@Composable
fun rememberPowerSave(): Boolean = com.iambishistha.omanote.platform.rememberPowerSave()

/** True inside the recorded content itself, where frosting would draw the recording into itself. */
val LocalInsideBackdrop = compositionLocalOf { false }

@Composable
fun rememberBackdropSource(): BackdropSource {
    val layer = rememberGraphicsLayer()
    val view = com.iambishistha.omanote.platform.currentWindowKey()
    return remember(layer, view) { BackdropSource(layer, view) }
}

/** Records what it wraps into [source] while drawing it as usual. */
fun Modifier.backdropSource(source: BackdropSource): Modifier = this
    .onGloballyPositioned { source.origin = it.screenPositionOrWindow() }
    .drawWithContent {
        source.layer.record { this@drawWithContent.drawContent() }
        drawLayer(source.layer)
    }

/**
 * The frosted fill behind a see-through overlay surface: a blurred copy of whatever is behind it.
 * Put it after the surface's clip and before its background. It does nothing where the surfaces
 * are solid (no scene), before Android 12, or inside the recorded content.
 */
@Composable
fun Modifier.frosted(radius: Dp = 28.dp): Modifier {
    val source = LocalBackdrop.current
    val translucent = Omanote.colors.surface.alpha < 1f
    val sameWindowInside = LocalInsideBackdrop.current && com.iambishistha.omanote.platform.currentWindowKey() === source?.view
    if (source == null || !translucent || sameWindowInside || LocalPowerSave.current || !com.iambishistha.omanote.platform.canBlurBehind) return this
    val blurred = rememberGraphicsLayer()
    // Where the recording is empty (no scene, nothing drawn there) the page's own canvas shows.
    val floor = LocalBaseColors.current.canvas
    var at by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { at = it.screenPositionOrWindow() }
        .drawBehind {
            val o = at - source.origin
            blurred.renderEffect = BlurEffect(radius.toPx(), radius.toPx(), TileMode.Clamp)
            blurred.record { translate(-o.x, -o.y) { drawLayer(source.layer) } }
            drawRect(floor)
            // A blur spreads past what it blurs: kept inside this surface, or it smears over its neighbour.
            clipRect { drawLayer(blurred) }
        }
}

/**
 * Where this is on screen; before its window is showing (the desktop's first layout) that can't be
 * asked yet, so where it is in the window, which is the same thing for the desktop's one window.
 */
private fun androidx.compose.ui.layout.LayoutCoordinates.screenPositionOrWindow(): Offset =
    runCatching { positionOnScreen() }.getOrElse { positionInWindow() }
