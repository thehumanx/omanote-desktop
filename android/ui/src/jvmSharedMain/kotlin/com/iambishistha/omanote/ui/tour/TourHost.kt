package com.iambishistha.omanote.ui.tour

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.iambishistha.omanote.ui.hints.placeBubble
import com.iambishistha.omanote.ui.scene.reducedMotion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.SurfaceRadius

/** Each target's bounds in this host's window, rewritten only when they move. */
internal class TourAnchors { val bounds = mutableStateMapOf<TourTarget, Rect>() }

internal val LocalTourAnchors = staticCompositionLocalOf<TourAnchors?> { null }

/** Marks this as [target], the thing a step's spotlight sits on; nothing outside a [TourHost]. */
@Composable
fun Modifier.tourAnchor(target: TourTarget): Modifier {
    val anchors = LocalTourAnchors.current ?: return this
    val mine = remember { arrayOfNulls<Rect>(1) }
    DisposableEffect(anchors, target) { onDispose { if (anchors.bounds[target] == mine[0]) anchors.bounds.remove(target) } }
    return onGloballyPositioned {
        val r = Rect(it.positionInWindow(), it.size.toSize())
        mine[0] = r
        if (anchors.bounds[target] != r) anchors.bounds[target] = r
    }
}

private val Settle = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)
private const val SCRIM_ALPHA = 0.55f

/**
 * One window's part of the walkthrough (spec 2026-11-17-android-walkthrough-design): the intro and
 * end cards, and for each step the spotlight on its target, if that target is in this window. While
 * a step is up, a touch anywhere but the target and the card is swallowed, and the card stays.
 * Skip, Done and system Back all call [onLeave].
 */
@Composable
fun TourHost(runner: TourRunner, onLeave: () -> Unit, content: @Composable () -> Unit) {
    val anchors = remember { TourAnchors() }
    val phase by runner.phase.collectAsState()
    var hostRect by remember { mutableStateOf<Rect?>(null) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var cardRect by remember { mutableStateOf<Rect?>(null) }
    val step = phase as? TourPhase.Step
    val origin = hostRect?.topLeft ?: Offset.Zero
    val target = step?.let { anchors.bounds[it.step.target] }?.translate(-origin)
    val pad = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }
    val cutout = target?.inflate(pad)
    // The card aims at the step's smaller part (the composer's kind switch) when it has one, so it
    // never sits over the text the person is about to write.
    val aim = step?.let { anchors.bounds[it.step.pointAt] }?.translate(-origin) ?: cutout
    // The room the card may use: above the keyboard, which the composer's window draws behind.
    val ime = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    val room = IntSize(hostSize.width, (hostSize.height - ime).coerceAtLeast(0))
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { hostSize = it.size; val r = Rect(it.positionInWindow(), it.size.toSize()); if (hostRect != r) hostRect = r }
            .pointerInput(cutout, cardRect) {
                if (cutout == null) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val allowed = cutout.contains(down.position) || cardRect?.contains(down.position) == true
                    if (!allowed) {
                        down.consume()
                        // The rest of this gesture goes nowhere either.
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                }
            },
    ) {
        CompositionLocalProvider(LocalTourAnchors provides anchors) { content() }
        // After the content, so it registers last and wins over the screen's own Back (a past day's "go to today").
        BackHandler(enabled = phase != TourPhase.Off, onBack = onLeave)
        when {
            phase == TourPhase.Intro -> IntroCard(onBegin = runner::begin, onSkip = onLeave)
            phase == TourPhase.End -> EndCard(onDone = onLeave)
            step != null && cutout != null -> {
                Scrim(cutout)
                StepCard(step, aim ?: cutout, room, onSkip = onLeave, onPlaced = { cardRect = it })
            }
        }
    }
}

/** The dimmed screen with a rounded hole on the target. */
@Composable
private fun Scrim(cutout: Rect) {
    val radius = with(androidx.compose.ui.platform.LocalDensity.current) { SurfaceRadius.toPx() }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                drawRect(Color.Black.copy(alpha = SCRIM_ALPHA))
                drawRoundRect(Color.Black, cutout.topLeft, cutout.size, CornerRadius(radius), blendMode = BlendMode.Clear)
            },
    )
}

/**
 * The tour card's fill. In dark it is lifted a step above every surface (white over the raised
 * surface, keeping the scene's hue), so it never blends into the sheet or sky it points at, and
 * always solid.
 */
fun tourCardFillOf(c: com.iambishistha.omanote.ui.theme.OmanoteColors, dark: Boolean): Color {
    // Always solid: under a scene the surfaces go see-through, and the sky must not show through the card.
    val raised = c.surfaceRaised.copy(alpha = 1f)
    return if (dark) Color.White.copy(alpha = 0.12f).compositeOver(raised) else raised
}

/** The step's card: its words, "N of 8" and Skip tour, beside the target, its pointer aimed at it. */
@Composable
private fun StepCard(step: TourPhase.Step, target: Rect, container: IntSize, onSkip: () -> Unit, onPlaced: (Rect) -> Unit) {
    val c = Omanote.colors
    val still = reducedMotion()
    val shown = remember(step.step) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(step.step) { if (!still) shown.animateTo(1f, tween(250, easing = Settle)) }
    var placement by remember { mutableStateOf<com.iambishistha.omanote.ui.hints.BubblePlacement?>(null) }
    val shape = RoundedCornerShape(SurfaceRadius)
    val dark = Omanote.dark
    val surface = tourCardFillOf(c, dark)
    Layout(
        content = {
            Column(
                Modifier
                    .widthIn(max = 260.dp)
                    .graphicsLayer {
                        alpha = shown.value
                        translationY = (1f - shown.value) * (if (placement?.above == false) -6.dp.toPx() else 6.dp.toPx())
                    }
                    .drawBehind {
                        val p = placement ?: return@drawBehind
                        val half = 8.dp.toPx()
                        val path = Path().apply {
                            if (p.above) { moveTo(p.pointerX - half, size.height - 1f); lineTo(p.pointerX, size.height + half); lineTo(p.pointerX + half, size.height - 1f) }
                            else { moveTo(p.pointerX - half, 1f); lineTo(p.pointerX, -half); lineTo(p.pointerX + half, 1f) }
                            close()
                        }
                        drawPath(path, surface)
                    }
                    .shadow(8.dp, shape)
                    .clip(shape)
                    .background(surface)
                    .then(if (dark) Modifier.border(1.dp, Color.White.copy(alpha = 0.1f), shape) else Modifier)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(step.step.text, color = c.ink, fontSize = 14.sp, lineHeight = 20.sp)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${step.number} of $TOUR_STEP_COUNT", color = c.inkFaint, fontSize = 12.sp)
                    Text("Skip tour", Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onSkip).padding(horizontal = 4.dp, vertical = 4.dp), color = c.inkFaint, fontSize = 12.sp)
                }
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val p = placeTourCard(target, IntSize(placeable.width, placeable.height), container, 14.dp.toPx(), 12.dp.toPx(), 40.dp.toPx())
        if (placement != p) placement = p
        onPlaced(Rect(Offset(p.x, p.y), Size(placeable.width.toFloat(), placeable.height.toFloat())))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(p.x.toInt(), p.y.toInt()) }
    }
}

/**
 * Where a step's card goes: as a tip bubble does (above, else below), but never past the bottom of
 * [room] (the space above the keyboard). A target too tall for either, the composer with the keyboard
 * up, gets the card inside its top edge.
 */
fun placeTourCard(target: Rect, card: IntSize, room: IntSize, gapPx: Float, edgePx: Float, minAbovePx: Float): com.iambishistha.omanote.ui.hints.BubblePlacement {
    val p = placeBubble(target, card, room, gapPx, edgePx, minAbovePx)
    val limit = room.height - edgePx
    if (p.above || p.y + card.height <= limit) return p
    val y = (target.top + edgePx).coerceAtMost(limit - card.height).coerceAtLeast(edgePx)
    return p.copy(y = y)
}
