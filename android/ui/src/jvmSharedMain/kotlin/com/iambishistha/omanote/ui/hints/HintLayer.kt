package com.iambishistha.omanote.ui.hints

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.scene.reducedMotion
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.delay

/** Where each tip's target sits in one window (the shell, or the composer's dialog). */
class HintAnchors {
    internal val at = mutableStateMapOf<HintId, LayoutCoordinates>()
    /** Each target's bounds in its window, rewritten only when it moves, so the bubble follows it. */
    internal val bounds = mutableStateMapOf<HintId, Rect>()
}

/** Unclipped bounds in the window (a row half under the fade still has its full size). */
private fun LayoutCoordinates.windowRect(): Rect = Rect(positionInWindow(), size.toSize())

val LocalHintAnchors = staticCompositionLocalOf<HintAnchors?> { null }

/** Marks this as the target [id]'s tip points at; nothing outside a [HintHost]. */
@Composable
fun Modifier.hintAnchor(id: HintId): Modifier {
    val anchors = LocalHintAnchors.current ?: return this
    // Two screens can hold the same target while one slides over the other: leaving removes only this one.
    val mine = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(anchors, id) { onDispose { if (anchors.at[id] === mine[0]) { anchors.at.remove(id); anchors.bounds.remove(id) } } }
    // Written only on a change (the coordinates object lives as long as the node), not every layout.
    return onGloballyPositioned {
        mine[0] = it
        if (anchors.at[id] !== it) anchors.at[id] = it
        val r = it.windowRect()
        if (anchors.bounds[id] != r) anchors.bounds[id] = r
    }
}

/** Where the bubble goes: its top-left, whether it's above the target, and the pointer's x within it. */
data class BubblePlacement(val x: Float, val y: Float, val above: Boolean, val pointerX: Float)

private const val POINTER_INSET_PX = 16f

/**
 * Above the target when there's [minAbovePx] to spare over the bubble, else below; [gapPx] from it,
 * [edgePx] inside the container's sides; the pointer aimed at the target's centre.
 */
fun placeBubble(target: Rect, bubble: IntSize, container: IntSize, gapPx: Float, edgePx: Float, minAbovePx: Float): BubblePlacement {
    val above = target.top - bubble.height - gapPx >= minAbovePx
    val cx = target.center.x
    val x = (cx - bubble.width / 2f).coerceIn(edgePx, (container.width - bubble.width - edgePx).coerceAtLeast(edgePx))
    val y = if (above) target.top - bubble.height - gapPx else target.bottom + gapPx
    val pointer = (cx - x).coerceIn(POINTER_INSET_PX, (bubble.width - POINTER_INSET_PX).coerceAtLeast(POINTER_INSET_PX))
    return BubblePlacement(x, y, above, pointer)
}

private val Settle = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)
private const val BEAT_MS = 600L

/**
 * One window's tips: wraps [content], shows the current tip from [ids] (one at a time) after a short
 * beat, unless [blocked] or its target isn't on screen. Tapping the bubble marks it seen; a tap
 * anywhere else only hides it until it's offered again (seen first, so it never blocks the tap).
 */
@Composable
fun HintHost(store: HintStore, ids: Set<HintId>, blocked: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val anchors = remember { HintAnchors() }
    val current by store.current.collectAsState()
    val shown = current?.takeIf { it in ids && !blocked }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        visible = false
        if (shown != null) { delay(BEAT_MS); visible = true }
    }
    var host by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var hostRect by remember { mutableStateOf<Rect?>(null) }
    var bubbleBounds by remember { mutableStateOf<Rect?>(null) }
    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { host = it; val r = it.windowRect(); if (hostRect != r) hostRect = r }
            .pointerInput(shown, visible) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val id = shown
                    if (visible && id != null && bubbleBounds?.contains(down.position) != true) store.hide(id)
                }
            },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalHintAnchors provides anchors) { content() }
        val id = shown
        val target = id?.let { anchors.at[it] }?.takeIf { it.isAttached }
        val root = host?.takeIf { it.isAttached }
        val targetRect = id?.let { anchors.bounds[it] }
        val origin = hostRect
        if (visible && id != null && target != null && root != null && targetRect != null && origin != null) {
            // Read from state, so the bubble moves with its target (a fling still settling, a preview landing).
            val rect = targetRect.translate(-origin.left, -origin.top)
            val onScreen = rect.bottom > 0f && rect.top < root.size.height && rect.width > 0f
            if (onScreen) Bubble(id, store.textOf(id), rect, root.size, onDismiss = { store.done(id) }, onPlaced = { bubbleBounds = it })
        }
    }
}

@Composable
private fun Bubble(id: HintId, text: String, target: Rect, container: IntSize, onDismiss: () -> Unit, onPlaced: (Rect) -> Unit) {
    val c = Omanote.colors
    val still = reducedMotion()
    val shown = remember(id) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(id) { if (!still) shown.animateTo(1f, tween(250, easing = Settle)) }
    var placement by remember { mutableStateOf<BubblePlacement?>(null) }
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    val ink = c.ink
    Layout(
        content = {
            Box(
                Modifier
                    .widthIn(max = 240.dp)
                    .graphicsLayer {
                        alpha = shown.value
                        val from = if (placement?.above == false) -6.dp.toPx() else 6.dp.toPx()
                        translationY = (1f - shown.value) * from
                    }
                    .drawBehind {
                        // The pointer: a small triangle toward the target, outside the rounded body.
                        val p = placement ?: return@drawBehind
                        val half = 8.dp.toPx()
                        val path = Path().apply {
                            if (p.above) { moveTo(p.pointerX - half, size.height - 1f); lineTo(p.pointerX, size.height + half); lineTo(p.pointerX + half, size.height - 1f) }
                            else { moveTo(p.pointerX - half, 1f); lineTo(p.pointerX, -half); lineTo(p.pointerX + half, 1f) }
                            close()
                        }
                        drawPath(path, ink)
                    }
                    .shadow(8.dp, shape)
                    .clip(shape)
                    .background(ink)
                    .clickable(onClickLabel = "Dismiss tip", onClick = onDismiss)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 13.dp, vertical = 9.dp),
            ) { Text(text, color = c.inkInverted, fontSize = 13.5.sp, lineHeight = 19.sp) }
        },
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val p = placeBubble(target, IntSize(placeable.width, placeable.height), container, 12.dp.toPx(), 12.dp.toPx(), 40.dp.toPx())
        if (placement != p) placement = p
        onPlaced(Rect(Offset(p.x, p.y), androidx.compose.ui.geometry.Size(placeable.width.toFloat(), placeable.height.toFloat())))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(p.x.toInt(), p.y.toInt()) }
    }
}
