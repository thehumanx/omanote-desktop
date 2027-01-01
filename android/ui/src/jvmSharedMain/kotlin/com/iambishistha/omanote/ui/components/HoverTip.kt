package com.iambishistha.omanote.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * A control's name, in a small dark label under it, while the pointer rests on it: for icon-only
 * buttons, whose icon alone can be unclear. Call it inside the control with its hover state. It
 * waits a moment before showing (a pointer passing over shows nothing) and fades in; it goes at
 * once when the pointer leaves. Phones have no hover, so it never shows there.
 * [placement]: under the control, or beside it where something drawn natively covers what's below.
 * [instant]: show without the wait (a label that changed under the pointer, like "Copied").
 * [wide]: a sentence rather than a name, wrapping at 240dp. [long]: a whole web address, wrapping at 400dp.
 */
@Composable
fun HoverTip(label: String, hovered: Boolean, instant: Boolean = false, placement: TipPlacement = TipPlacement.Below, wide: Boolean = false, long: Boolean = false) {
    var shown by remember { mutableStateOf(false) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(hovered, instant) {
        if (hovered) {
            if (!instant && !shown) kotlinx.coroutines.delay(TIP_WAIT_MS)
            shown = true
            fade.animateTo(1f, tween(TIP_FADE_MS))
        } else {
            shown = false
            fade.snapTo(0f)
        }
    }
    if (!shown) return
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    Popup(popupPositionProvider = remember(gap, placement) { TipPosition(gap, placement) }) {
        val c = Omanote.colors
        Text(
            label,
            color = c.inkInverted,
            fontSize = 12.sp,
            maxLines = if (long) 12 else if (wide) 3 else 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp,
            modifier = Modifier.then(if (long) Modifier.widthIn(max = 400.dp) else if (wide) Modifier.widthIn(max = 240.dp) else Modifier).graphicsLayer { alpha = fade.value }.clip(RoundedCornerShape(6.dp)).background(c.ink).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Where a [HoverTip] sits: under its control, over it (where below would cover what it acts on), or beside it before (Start) or after (End) it. */
enum class TipPlacement { Below, Above, Start, End }

/** Centred under the control, or beside it and level with it; kept inside the window. */
private class TipPosition(private val gap: Int, private val placement: TipPlacement) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val level = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
        return when (placement) {
            TipPlacement.Below -> IntOffset((anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2).coerceIn(0, maxX), anchorBounds.bottom + gap)
            TipPlacement.Above -> IntOffset((anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2).coerceIn(0, maxX), (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(0))
            TipPlacement.Start -> IntOffset((anchorBounds.left - gap - popupContentSize.width).coerceIn(0, maxX), level)
            TipPlacement.End -> IntOffset((anchorBounds.right + gap).coerceIn(0, maxX), level)
        }
    }
}

/** How long the pointer rests before a tip shows, and how long it takes to fade in. */
private const val TIP_WAIT_MS = 450L
private const val TIP_FADE_MS = 120
