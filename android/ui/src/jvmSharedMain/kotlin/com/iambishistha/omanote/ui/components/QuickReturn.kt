package com.iambishistha.omanote.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Velocity
import com.iambishistha.omanote.ui.theme.Motion
import kotlin.math.roundToInt

/**
 * A page's header that scrolls away with the page and comes back the moment you scroll up, so
 * its controls are never a long scroll away. Put [connection] on a parent of the page's scroller
 * and [quickReturn] on the header, above the scroller.
 */
@Stable
class QuickReturnState {
    /** How far the header has slid up: 0 (shown) to its height (gone). */
    var hidden by mutableFloatStateOf(0f)
        private set
    internal var height = 0f

    fun show() { hidden = 0f }

    /**
     * Whether the page under the header really scrolls up in this gesture: unknown until it has
     * had a move of its own. A page that fits never hides its header.
     */
    private var pageScrolls: Boolean? = null

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (height <= 0f || available.y == 0f) return Offset.Zero
            // Hiding waits until the page has shown it scrolls (its first move goes to the page).
            if (available.y < 0f && pageScrolls != true) return Offset.Zero
            val next = (hidden - available.y).coerceIn(0f, height)
            val used = hidden - next
            hidden = next
            return Offset(0f, used)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y < 0f) pageScrolls = true
            else if (available.y < 0f && pageScrolls == null) pageScrolls = false
            return Offset.Zero
        }

        // Let go half-way and it settles to whichever side is nearer; the next gesture asks the page again.
        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            pageScrolls = null
            if (hidden > 0f && hidden < height) {
                val to = if (hidden > height / 2) height else 0f
                val anim = Animatable(hidden)
                anim.animateTo(to, tween(Motion.FAST, easing = Motion.EaseOut)) { hidden = value }
            }
            return Velocity.Zero
        }
    }
}

/**
 * At the top of [list] the header always shows. The list can get there without a scroll up (a jump,
 * or rows going away), and at the top there is nothing left to scroll that would bring it back.
 */
@androidx.compose.runtime.Composable
fun QuickReturnState.ShowAtTop(list: androidx.compose.foundation.lazy.LazyListState) {
    androidx.compose.runtime.LaunchedEffect(this, list) {
        androidx.compose.runtime.snapshotFlow { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 }
            .collect { atTop -> if (atTop) show() }
    }
}

/** Lays the header out with its top [QuickReturnState.hidden] slid out of view, giving the room to the page below. */
fun Modifier.quickReturn(state: QuickReturnState): Modifier = clipToBounds().layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0))
    state.height = p.height.toFloat()
    val shift = state.hidden.coerceAtMost(p.height.toFloat()).roundToInt()
    layout(p.width, p.height - shift) { p.place(0, -shift) }
}
