package com.iambishistha.omanote.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.iambishistha.omanote.ui.composer.composerRiseAlpha
import com.iambishistha.omanote.ui.composer.composerRiseOffset
import com.iambishistha.omanote.ui.folders.FOLD_MS
import com.iambishistha.omanote.ui.theme.Motion

/**
 * An open page over the screen it was opened from. [beneath] stays composed the whole time, so
 * the canvas keeps its scroll and open folder; the page rises a short way and fades in, the way a
 * lifted folder and the composer do, and sinks back the same way when it closes.
 */
@Composable
fun PageLayer(page: Route.Page?, beneath: @Composable () -> Unit = {}, backdrop: @Composable () -> Unit = {}, content: @Composable (Route.Page) -> Unit) {
    var shown by remember { mutableStateOf(page) }
    if (page != null && page != shown) shown = page
    // 1 = away (just below and clear), 0 = settled.
    val away = remember { Animatable(1f) }
    LaunchedEffect(page) {
        if (page != null) away.animateTo(0f, tween(FOLD_MS, easing = Motion.EaseOut))
        else if (shown != null) {
            away.animateTo(1f, tween(Motion.BASE, easing = Motion.EaseOut))
            shown = null
        }
    }
    Box(Modifier.fillMaxSize()) {
        // Out of a screen reader's way while a page covers it.
        Box(Modifier.fillMaxSize().then(if (shown != null) Modifier.clearAndSetSemantics {} else Modifier)) { beneath() }
        val route = shown ?: return@Box
        // The page's background stays still and only fades in: the page's content rises over it.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = composerRiseAlpha(away.value) }) { backdrop() }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val room = constraints.maxHeight
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = composerRiseOffset(away.value, room)
                        alpha = composerRiseAlpha(away.value)
                    }
                    // Taps on the page's empty space stay on the page, never reaching the screen beneath.
                    .clickable(remember { MutableInteractionSource() }, indication = null) {},
            ) { content(route) }
        }
    }
}
