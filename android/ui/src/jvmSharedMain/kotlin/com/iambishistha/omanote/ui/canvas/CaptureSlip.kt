package com.iambishistha.omanote.ui.canvas

import com.iambishistha.omanote.ui.components.chromeBead
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateFloat
import com.iambishistha.omanote.ui.theme.frosted
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.composer.DraftMode
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.OverlayColors
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * The capture slip at the bottom of the canvas (spec §4): a frosted full pill that reads as a
 * field waiting for you: a blinking caret before the words, and the chrome "+" bead at its end.
 * Today it says the time-of-day greeting, faint, then the question; on a past day only where the
 * writing goes ([prompt]). Tapping anywhere opens the composer in its last kind ([onOpen]). Each
 * time it appears, one slow sheen crosses it (not with reduced motion). The sections float the
 * same pill with their own words ("Add a todo"), opening their own kind.
 */
@Composable
fun CaptureSlip(prompt: String, onOpen: (DraftMode?) -> Unit, modifier: Modifier = Modifier, greeting: String? = null, label: String = "Write it down") = OverlayColors {
    val c = Omanote.colors
    com.iambishistha.omanote.platform.RecomposeProbe("CaptureSlip")
    val still = com.iambishistha.omanote.ui.scene.reducedMotion()
    // The caret blinks like a text cursor (steady with reduced motion): on for 0.5 s, a 0.1 s fade
    // out, off for 0.4 s, a 0.1 s fade in. Driven between the fades by a sleeping coroutine, not an
    // infinite transition, which ticks the frame clock every frame and kept the whole window
    // redrawing at 60 fps while idle. Read at draw time, so the slip doesn't recompose for it.
    val caret = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    androidx.compose.runtime.LaunchedEffect(still) {
        caret.floatValue = 1f
        if (still) return@LaunchedEffect
        // Infinite-animation frames, which UI tests don't wait for (a blink never settles).
        suspend fun fade(to: Float) {
            val from = caret.floatValue
            val start = androidx.compose.animation.core.withInfiniteAnimationFrameNanos { it }
            var t = 0f
            while (t < 1f) {
                t = androidx.compose.animation.core.withInfiniteAnimationFrameNanos { ((it - start) / 100_000_000f).coerceAtMost(1f) }
                caret.floatValue = from + (to - from) * t
            }
        }
        while (true) {
            kotlinx.coroutines.delay(500); fade(0f)
            kotlinx.coroutines.delay(400); fade(1f)
        }
    }
    // One sheen across the pill as it appears, then it rests.
    val sheen = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!still) { kotlinx.coroutines.delay(450); sheen.animateTo(1f, androidx.compose.animation.core.tween(1400, easing = com.iambishistha.omanote.ui.theme.Motion.EaseInOut)) }
    }
    val sheenInk = if (com.iambishistha.omanote.ui.theme.LocalDarkTheme.current) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f) else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.55f)
    Row(
        modifier
            .fillMaxWidth()
            // Solid on every screen, with a soft shadow under it.
            .shadow(10.dp, CircleShape, ambientColor = c.ink.copy(alpha = 0.10f), spotColor = c.ink.copy(alpha = 0.16f))
            .clip(CircleShape)
            .background(com.iambishistha.omanote.ui.theme.LocalBaseColors.current.surface)
            .drawWithContent {
                drawContent()
                val p = sheen.value
                if (p in 0.001f..0.999f) {
                    // A soft diagonal band, a third of the pill wide, moving left to right.
                    val band = size.width / 3f
                    val x = -band + (size.width + band * 2f) * p
                    drawRect(androidx.compose.ui.graphics.Brush.linearGradient(
                        0f to androidx.compose.ui.graphics.Color.Transparent, 0.5f to sheenInk, 1f to androidx.compose.ui.graphics.Color.Transparent,
                        start = androidx.compose.ui.geometry.Offset(x - band / 2f, 0f), end = androidx.compose.ui.geometry.Offset(x + band / 2f, size.height),
                    ))
                }
            }
            .border(1.dp, c.line, CircleShape)
            .clickable { onOpen(null) }
            .semantics(mergeDescendants = true) { contentDescription = label; role = Role.Button }
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.padding(end = 8.dp).size(width = 2.dp, height = 18.dp).graphicsLayer { alpha = caret.floatValue }.clip(CircleShape).background(com.iambishistha.omanote.ui.theme.BrandCta))
        // The greeting gives way first when the line is tight; the question always shows whole.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (greeting != null) {
                Text("$greeting. ", Modifier.weight(1f, fill = false), color = c.inkFaint, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(prompt, color = c.inkMuted, fontSize = 15.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.padding(start = 8.dp).size(36.dp).chromeBead(CircleShape, elevation = 2.dp), contentAlignment = Alignment.Center) {
            Icon(Phosphor.Plus, contentDescription = null, tint = c.navActiveInk, modifier = Modifier.size(18.dp))
        }
    }
}
