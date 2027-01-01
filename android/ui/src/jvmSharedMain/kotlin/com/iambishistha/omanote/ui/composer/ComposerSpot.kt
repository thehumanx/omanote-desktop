package com.iambishistha.omanote.ui.composer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize

/** The bar and the composer it turns into share one place (spec 2027-01-01-composer-in-place-design). */
class ComposerSpot {
    /** The bar's bounds in the window, which the composer opens over. */
    var bar by mutableStateOf<Rect?>(null)

    /** The composer is showing, or still closing: the bar is kept in its place but not drawn. */
    var up by mutableStateOf(false)

    /** How many pixels of the screen above the bar the composer covers (with the keyboard under it). */
    var rise by mutableIntStateOf(0)

    /** The folder list is up, so the composer's tip stays away. */
    var picking by mutableStateOf(false)
}

val LocalComposerSpot = staticCompositionLocalOf<ComposerSpot?> { null }

/** Set while the composer closes: it puts itself away, then calls this to be let go. */
val LocalComposerLeaving = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

/**
 * A tap anywhere here calls [onTap] and goes no further, while everything else (scrolling, the
 * wheel, hovering) reaches what's underneath: the canvas stays usable behind the composer, but the
 * tap that closes it doesn't also open something.
 */
internal fun Modifier.tapOnly(onTap: () -> Unit): Modifier = this then TapOnly(onTap)

private data class TapOnly(val onTap: () -> Unit) : ModifierNodeElement<TapOnlyNode>() {
    override fun create() = TapOnlyNode(onTap)
    override fun update(node: TapOnlyNode) { node.onTap = onTap }
}

private class TapOnlyNode(var onTap: () -> Unit) : Modifier.Node(), PointerInputModifierNode, CompositionLocalConsumerModifierNode {
    private var down: androidx.compose.ui.geometry.Offset? = null

    override fun sharePointerInputWithSiblings() = true

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        val change = pointerEvent.changes.singleOrNull() ?: run { down = null; return }
        val start = down
        when {
            // Not one the walkthrough already swallowed.
            change.changedToDown() -> down = change.position
            start != null && (change.position - start).getDistance() > currentValueOf(LocalViewConfiguration).touchSlop -> down = null
            start != null && change.changedToUpIgnoreConsumed() -> { down = null; change.consume(); onTap() }
        }
    }

    override fun onCancelPointerInput() { down = null }
}
