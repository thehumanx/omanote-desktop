package com.iambishistha.omanote.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.theme.Motion

/** The default edge band. */
val EDGE_FADE: Dp = 72.dp

/** The floating pill (CaptureSlip): a 36dp bead with 6dp around it, 12dp above the system navigation bar. */
val PILL_HEIGHT: Dp = 48.dp
private val PILL_GAP: Dp = 12.dp

/**
 * Where the bottom band ends on a screen with the floating pill: halfway down the pill. The band
 * ([PILL_HEIGHT] deep) then straddles the pill's top edge, half above it and half behind it, so
 * rows slip under the pill instead of showing in the gap below it.
 */
@Composable
fun pillFadeInset(): Dp = navigationBarHeight() + PILL_GAP + PILL_HEIGHT / 2

@Composable
private fun navigationBarHeight(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** A scroller under the floating pill: the bottom band sits on the pill ([pillFadeInset]). */
@Composable
fun Modifier.pillEdgeFade(state: ScrollableState): Modifier =
    scrollEdgeFade(state, bottom = PILL_HEIGHT, bottomInset = pillFadeInset())

/**
 * A plain vertical scroller whose content dissolves at both edges ([scrollEdgeFade]). With no pill
 * over it, the bottom band is the pill's depth and ends at the system navigation bar.
 */
@Composable
fun Modifier.fadingVerticalScroll(state: androidx.compose.foundation.ScrollState = androidx.compose.foundation.rememberScrollState(), bottom: Dp = PILL_HEIGHT): Modifier =
    scrollEdgeFade(state, bottom = bottom, bottomInset = navigationBarHeight()).verticalScroll(state)

/**
 * useScrollEdgeFade, grown into a dissolve: content slides into a blurred, fading top and bottom
 * edge ([edgeDissolve]) instead of hard-clipping mid-line. Each edge eases in only while there is
 * content past it, so unscrolled content at the top and the last row at the end stay sharp. Put
 * it on the scroller itself, before its scroll modifier.
 */
@Composable
fun Modifier.scrollEdgeFade(state: ScrollableState, top: Dp = EDGE_FADE, bottom: Dp = top, bottomInset: Dp = 0.dp): Modifier {
    val topReach by animateFloatAsState(if (state.canScrollBackward) 1f else 0f, tween(Motion.SLOW, easing = Motion.EaseOut), label = "edge-top")
    val bottomReach by animateFloatAsState(if (state.canScrollForward) 1f else 0f, tween(Motion.SLOW, easing = Motion.EaseOut), label = "edge-bottom")
    return edgeDissolve(top, bottom, bottomInset, topReach = { topReach }, bottomReach = { bottomReach })
}
