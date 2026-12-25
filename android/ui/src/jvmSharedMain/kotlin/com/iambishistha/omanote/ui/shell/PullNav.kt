package com.iambishistha.omanote.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** The pages the pull-down row moves between, in order. */
val NAV_SECTIONS: List<Pair<String, Route>> = listOf(
    "Today" to Route.Canvas,
    "Todos" to Route.Todos(),
    "Notes" to Route.Notes(),
    "Bookmarks" to Route.Bookmarks(),
    "Events" to Route.Events,
    "Pages" to Route.Pages,
    "Files" to Route.Files,
)

/** Where [route] sits in the row, or null where the pull doesn't work (an open folder, a page, settings…). */
fun navIndex(route: Route): Int? = when {
    route.hasOpenFolder -> null
    else -> NAV_SECTIONS.indexOfFirst { (_, r) -> r::class == route::class }.takeIf { it >= 0 }
}

/** The section [delta] steps from [route] along the row, or null past either end. */
fun navStep(route: Route, delta: Int): Route? {
    val i = navIndex(route) ?: return null
    return NAV_SECTIONS.getOrNull(i + delta)?.second
}

/**
 * How far the page is pulled down over the hidden row. [openPx] is the row's height: the page
 * rests there while the row is open. Drags move [offset] directly; letting go settles it.
 */
class PullNavState(val openPx: Float, private val scope: CoroutineScope) {
    var offset by mutableFloatStateOf(0f)
        private set
    var open by mutableStateOf(false)
        private set
    private var settling: Job? = null

    /** Anything of the row showing. */
    val showing: Boolean get() = offset > 0.5f || open

    /**
     * A finger moved the page by [dy]. The page hangs on a rubber band: it follows the finger
     * ever more slowly and never passes [stretch], so opening takes a deliberate pull (about
     * 180dp of finger travel to reach the row's height).
     */
    fun dragBy(dy: Float) {
        settling?.cancel()
        offset = band(fingerFor(offset) + dy)
    }

    private val stretch = openPx * 2f
    private val give = openPx * 3f
    private fun band(finger: Float): Float = if (finger <= 0f) 0f else stretch * (1f - exp(-finger / give))
    private fun fingerFor(o: Float): Float = -give * ln(1f - (o / stretch).coerceIn(0f, 0.999f))

    /**
     * The finger let go: open once the page has reached the row's full height, or on a firm
     * flick down that's already most of the way there. Anything less springs back.
     */
    fun settle(velocityY: Float) {
        val shouldOpen = when {
            velocityY < -1500f -> false
            offset >= openPx -> true
            velocityY > 2500f && offset >= openPx * 0.6f -> true
            else -> false
        }
        animateTo(shouldOpen)
    }

    fun close() = animateTo(false)

    /**
     * The walkthrough's demo: the page dips part way on its own, showing the row, holds, and settles
     * back. A finger on the page (dragBy) cancels it; the returned job ends either way.
     */
    fun peek(): Job {
        if (open || offset > 0.5f) return Job().apply { complete() }
        settling?.cancel()
        return scope.launch {
            animate(0f, openPx * 0.6f, animationSpec = tween(Motion.DRAWER, easing = Motion.Drawer)) { v, _ -> offset = v }
            kotlinx.coroutines.delay(700)
            animate(offset, 0f, animationSpec = tween(Motion.SLOW, easing = Motion.EaseOut)) { v, _ -> offset = v }
        }.also { settling = it }
    }

    /** Closes at once, with no motion (the route left the sections). */
    fun reset() { settling?.cancel(); open = false; offset = 0f }

    private fun animateTo(opening: Boolean) {
        open = opening
        settling?.cancel()
        val from = offset
        val to = if (opening) openPx else 0f
        settling = scope.launch {
            // Opens on the drawer curve; closes a touch quicker.
            animate(from, to, animationSpec = tween(if (opening) Motion.DRAWER else Motion.SLOW, easing = if (opening) Motion.Drawer else Motion.EaseOut)) { v, _ -> offset = v }
        }
    }
}

/**
 * Picks up what a screen's list leaves over: a drag down when the list is already at its top
 * pulls the page; a drag up while pulled pushes it back first; letting go settles. Flings
 * never pull: only a finger does.
 */
class PullNavConnection(private val state: PullNavState, private val enabled: () -> Boolean) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (state.offset > 0f && !state.open && available.y < 0f && source == NestedScrollSource.UserInput) {
            val take = maxOf(available.y, -state.offset)
            state.dragBy(take)
            return Offset(0f, take)
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (enabled() && !state.open && available.y > 0f && source == NestedScrollSource.UserInput) {
            state.dragBy(available.y)
            return Offset(0f, available.y)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (state.offset > 0f && !state.open) {
            state.settle(available.y)
            return available
        }
        return Velocity.Zero
    }
}

/**
 * The gestures on the row and on the lowered page: a sideways drag steps one name per
 * [stepPx] (left is the next page); an up/down drag moves the page and settles on release; a
 * tap is [onTap]. Everything is consumed, so the page underneath takes no touches.
 */
fun Modifier.navGestures(
    stepPx: Float,
    onStep: (Int) -> Unit,
    onVertical: ((Float) -> Unit)? = null,
    onVerticalEnd: ((Float) -> Unit)? = null,
    onTap: (() -> Unit)? = null,
): Modifier = pointerInput(stepPx, onStep, onVertical, onVerticalEnd, onTap) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        var axis = 0 // 0 undecided, 1 sideways, 2 up/down
        var total = Offset.Zero
        var stepped = 0f
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            tracker.addPosition(change.uptimeMillis, change.position)
            val delta = change.position - change.previousPosition
            total += delta
            if (axis == 0 && total.getDistance() > viewConfiguration.touchSlop) {
                axis = if (abs(total.x) > abs(total.y)) 1 else if (onVertical != null) 2 else 1
            }
            when (axis) {
                1 -> {
                    stepped += delta.x
                    while (stepped <= -stepPx) { stepped += stepPx; onStep(1) }
                    while (stepped >= stepPx) { stepped -= stepPx; onStep(-1) }
                }
                2 -> onVertical?.invoke(delta.y)
            }
            if (axis != 0) change.consume()
            if (!change.pressed) {
                when (axis) {
                    0 -> onTap?.invoke()
                    2 -> onVerticalEnd?.invoke(tracker.calculateVelocity().y)
                }
                break
            }
        }
    }
}

/**
 * A page's title, the canvas's day and the pulled-down names are one size, as each stands in for the
 * other: 36, smaller with the phone's text size, and never past their 40dp line with a larger one.
 */
@Composable
fun titleSize(size: Float = 36f): androidx.compose.ui.unit.TextUnit = with(androidx.compose.ui.platform.LocalDensity.current) { minOf(size, size.dp.toSp().value).sp }

/** True while the name row stands in for the page's own heading: the heading hides under it. */
val LocalNavTitleHidden = androidx.compose.runtime.compositionLocalOf { false }

/**
 * The name row, drawn exactly where a page's heading sits and at its size: the current page's
 * name first, where its heading was, the others fading in beside it as the page drops. Swipe it
 * to scroll freely and tap a name to open it; when the page changes (a swipe on the lowered
 * page), the row glides so the current name lands in the heading's place.
 */
@Composable
fun NavRow(current: Int, reveal: Float, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Omanote.colors
    val scroll: ScrollState = rememberScrollState()
    val starts = remember { mutableStateMapOf<Int, Int>() }
    var viewport by remember { mutableStateOf(0) }
    var lastWidth by remember { mutableStateOf(0) }
    // The row appears already lined up on the current name (no slide from "Today" across); it
    // only glides when the page changes while it's out. Hidden until that first placement.
    var placed by remember { mutableStateOf(false) }
    var placedOn by remember { mutableStateOf(current) }
    LaunchedEffect(current, starts[current], scroll.maxValue, viewport) {
        val x = starts[current] ?: return@LaunchedEffect
        if (viewport == 0) return@LaunchedEffect
        // The room after the last name is sized from the viewport, so for a frame the row can't
        // reach a name near the end yet: showing it then flashed "Events" at the right edge before
        // it jumped into place. Wait until the current name can actually be lined up.
        if (x > scroll.maxValue) return@LaunchedEffect
        val target = x.coerceIn(0, scroll.maxValue)
        if (placed && current != placedOn) scroll.animateScrollTo(target, tween(Motion.SLOW, easing = Motion.EaseOut)) else scroll.scrollTo(target)
        placedOn = current
        placed = true
    }
    Row(
        modifier
            .graphicsLayer { alpha = if (placed) 1f else 0f }
            .onSizeChanged { viewport = it.width }
            // A swipe on the names just scrolls them, so you can look along the row and tap the one
            // you want; nothing opens until you tap. Swiping on the lowered page still steps pages.
            .horizontalScroll(scroll)
            .padding(start = 16.dp)
            // The title's line, whatever size the names are.
            .height(40.dp)
            .testTag("nav-row"),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NAV_SECTIONS.forEachIndexed { i, (name, _) ->
            val ink by animateColorAsState(if (i == current) c.ink else c.inkFaint, tween(Motion.BASE, easing = Motion.EaseOut), label = "nav-ink")
            Text(
                name,
                Modifier
                    .onGloballyPositioned { starts[i] = it.positionInParent().x.roundToInt(); if (i == NAV_SECTIONS.lastIndex) lastWidth = it.size.width }
                    // Fully revealed, the other names are plain faint ink (4.8:1), not faded below 3:1.
                    .graphicsLayer { alpha = if (i == current) 1f else reveal }
                    .clickable { onSelect(i) }
                    .semantics { role = Role.Tab; selected = i == current },
                color = ink,
                fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current,
                fontSize = titleSize(),
                lineHeight = titleSize(40f),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                // Drawn past its 40dp line, so the tails of g, p and y aren't cut off.
                overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
            )
        }
        // Room after the last name, just enough for "Events" to slide into the heading's place and
        // no further: the row never scrolls past it into blank space.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val gap = with(density) { 20.dp.roundToPx() }
        androidx.compose.foundation.layout.Spacer(Modifier.width(with(density) { (viewport - lastWidth - gap).coerceAtLeast(0).toDp() }))
    }
}
