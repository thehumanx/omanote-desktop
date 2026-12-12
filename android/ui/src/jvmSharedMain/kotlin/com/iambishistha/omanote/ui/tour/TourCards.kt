package com.iambishistha.omanote.ui.tour

import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import com.iambishistha.omanote.ui.scene.reducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.shell.DefaultAvatar
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.SurfaceRadius

private val Settle = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)

/**
 * A full-screen card over the practice canvas, its words and buttons at the bottom, in thumb reach.
 * A screen of its own: the app's background scene, with none of the canvas showing through, the
 * way the Welcome stands on it. It eases in: the backdrop fades up ([fadeIn]; the intro's is there
 * from the start), then the words rise into place a beat later (still, under reduced motion).
 */
@Composable
private fun TourCard(fadeIn: Boolean = true, content: @Composable () -> Unit) {
    val still = reducedMotion()
    // The intro follows onboarding on the same scene: its backdrop is there from the first frame, or
    // the practice canvas beneath would flash through it.
    val backdrop = remember { Animatable(if (still || !fadeIn) 1f else 0f) }
    val words = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        if (fadeIn) launch { backdrop.animateTo(1f, tween(280, easing = Settle)) }
        delay(90)
        words.animateTo(1f, tween(380, easing = Settle))
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = backdrop.value }
            .background(LocalBaseColors.current.canvas.copy(alpha = 1f))
            // Nothing behind the card takes a tap.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        LocalTourBackdrop.current()
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 32.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.widthIn(max = com.iambishistha.omanote.ui.shell.StepMaxWidth).fillMaxWidth().graphicsLayer {
                alpha = words.value
                translationY = (1f - words.value) * 16.dp.toPx()
            },
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) { content() }
        }
    }
}

@Composable
private fun Headline(text: String) =
    Text(text, Modifier.padding(bottom = 24.dp), color = Omanote.colors.ink, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)

/** The intro: what omanote is for, then Show me how or Skip. */
@Composable
fun IntroCard(onBegin: () -> Unit, onSkip: () -> Unit) = TourCard(fadeIn = false) {
    DefaultAvatar(Modifier.padding(bottom = 20.dp).size(44.dp))
    Headline("For the thoughts that show up mid-day. Jot one down in a second, before it's gone.")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OButton("Skip", onSkip, Modifier.weight(1f), variant = ButtonVariant.Soft, large = true)
        OButton("Show me how", onBegin, Modifier.weight(1f), large = true)
    }
}

/** The end: off to the real canvas, and the one thing the practice canvas can't show (Share from other apps). */
@Composable
fun EndCard(onDone: () -> Unit) = TourCard {
    val c = Omanote.colors
    val shape = RoundedCornerShape(SurfaceRadius)
    Headline("That's it. Now jot down something real.")
    Text(
        com.iambishistha.omanote.platform.forDevice(
            "You can also save from other apps. Tap Share there and choose omanote. Links become bookmarks, each in a folder for the app it came from, like Instagram or YouTube. Text becomes a note.",
            "To save a link, copy it, press + and choose Bookmark. Pair your phone in Settings → Sync and what you save there shows up here too.",
        ),
        Modifier.fillMaxWidth().padding(bottom = 20.dp).border(1.dp, c.line, shape).padding(horizontal = 14.dp, vertical = 12.dp),
        color = c.inkMuted, fontSize = 14.sp, lineHeight = 20.sp,
    )
    OButton("Done", onDone, Modifier.fillMaxWidth(), large = true)
}

/**
 * Leaving the tour from its intro or end card (Skip, Done): the card's backdrop stays over the real
 * canvas for a frame and fades away, so the canvas eases in rather than cutting in. [pending] while
 * that's owed; [onDone] once it's over.
 */
@Composable
fun TourCardExit(pending: Boolean, onDone: () -> Unit) {
    if (!pending) return
    val still = reducedMotion()
    val shown = remember { Animatable(if (still) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!still) shown.animateTo(0f, tween(360, easing = Settle))
        onDone()
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = shown.value }
            .background(LocalBaseColors.current.canvas.copy(alpha = 1f)),
    ) { LocalTourBackdrop.current() }
}
