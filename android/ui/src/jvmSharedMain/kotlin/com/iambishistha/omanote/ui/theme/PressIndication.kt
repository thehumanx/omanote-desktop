package com.iambishistha.omanote.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The press state for every clickable: a soft ink wash with rounded corners, reaching a little past wider targets, that fades in on
 * press and out on release, in place of Material's square-edged ripple. Anything clipped to a
 * shape (a circle, a pill) still shows the wash in that shape.
 *
 * Keyboard focus draws a 2dp ring in the focus token (with a 1dp page-colour hairline inside),
 * within the control's own bounds: a circle
 * for icon buttons, rounded for rows (WCAG 2.4.7). A click doesn't focus a clickable and touch
 * never shows it, so the ring is only ever there for someone moving with Tab.
 */
object RoundedPress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RoundedPressNode(interactionSource, danger = false)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 7
}

/** Only [RoundedPress]'s keyboard focus ring, no press wash: for controls with their own press
 *  feedback (a segment's sliding bead, a switch's thumb), which used to pass `indication = null`
 *  and so showed nothing when reached with Tab. */
object FocusRing : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RoundedPressNode(interactionSource, danger = false, wash = false)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 13
}

/** [RoundedPress] in the danger colour, for destructive rows (Delete): a red tint, not grey. */
object DangerPress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RoundedPressNode(interactionSource, danger = true)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 11
}

private class RoundedPressNode(private val source: InteractionSource, private val danger: Boolean, private val wash: Boolean = true) :
    Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val alpha = Animatable(0f)
    private var pressJob: Job? = null
    private var focused = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> { focused = true; invalidateDraw() }
                    is FocusInteraction.Unfocus -> { focused = false; invalidateDraw() }
                    is PressInteraction.Press -> if (wash) {
                        pressJob = coroutineScope.launch { alpha.animateTo(1f, tween(Motion.FAST, easing = Motion.EaseOut)) { invalidateDraw() } }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> if (wash) {
                        val press = pressJob
                        coroutineScope.launch {
                            // A quick tap still shows the wash in full before it fades.
                            press?.join()
                            alpha.animateTo(0f, tween(Motion.BASE, easing = Motion.EaseOut)) { invalidateDraw() }
                        }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val colors = currentValueOf(LocalOmanoteColors)
        if (focused) {
            val w = 2.dp.toPx()
            val r = if (size.width > 48.dp.toPx()) minOf(12.dp.toPx(), size.height / 2f) else size.minDimension / 2f
            drawRoundRect(
                if (danger) colors.dangerInk else colors.focus,
                topLeft = Offset(w / 2, w / 2),
                size = Size(size.width - w, size.height - w),
                cornerRadius = CornerRadius(r - w / 2, r - w / 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(w),
            )
            // A hairline of the opaque page colour just inside, so the ring still shows on a fill
            // the same colour as the focus ink (dark theme's light bead under a chosen segment).
            val h = 1.dp.toPx()
            drawRoundRect(
                currentValueOf(LocalBaseColors).canvas,
                topLeft = Offset(w + h / 2, w + h / 2),
                size = Size(size.width - 2 * w - h, size.height - 2 * w - h),
                cornerRadius = CornerRadius((r - w - h / 2).coerceAtLeast(0f), (r - w - h / 2).coerceAtLeast(0f)),
                style = androidx.compose.ui.graphics.drawscope.Stroke(h),
            )
        }
        val a = alpha.value
        if (a <= 0f) return
        val ink = if (danger) colors.dangerInk else colors.ink
        // Rows, headings and text links: the wash reaches a little past the content, so the text
        // never sits on its edge. Icon buttons keep the wash to their own bounds; anything clipped to
        // a shape (a pill, a card) clips the wash with it.
        val wide = size.width > 48.dp.toPx()
        val dx = if (wide) 8.dp.toPx() else 0f
        val dy = if (wide) 4.dp.toPx() else 0f
        val r = if (wide) 12.dp.toPx() else minOf(10.dp.toPx(), size.minDimension / 2f)
        drawRoundRect(
            ink.copy(alpha = (if (danger) 0.10f else 0.07f) * a),
            topLeft = Offset(-dx, -dy),
            size = Size(size.width + 2 * dx, size.height + 2 * dy),
            cornerRadius = CornerRadius(r, r),
        )
    }
}
