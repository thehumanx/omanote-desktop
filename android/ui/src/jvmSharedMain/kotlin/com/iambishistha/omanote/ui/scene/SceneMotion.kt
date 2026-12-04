package com.iambishistha.omanote.ui.scene

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.random.Random

/** The one slow movement each painted scene gets (the afternoon stays still) (website scene-motion spec), on Android only on the Welcome. */
enum class SceneMovement { MIST, LIGHT_BAND, REFLECTION, STARS, AURORA }

fun sceneMovement(scene: String): SceneMovement? = when (scene) {
    "morning" -> SceneMovement.MIST
    "meadow" -> SceneMovement.LIGHT_BAND
    "evening" -> SceneMovement.REFLECTION
    "night" -> SceneMovement.STARS
    "aurora" -> SceneMovement.AURORA
    else -> null
}

/**
 * The scene breathing over its still painting, drawn in code so no extra images are baked: mist
 * drifting, a band of light passing, the reflection brightening, stars
 * twinkling, the aurora glowing. Slow on purpose; nothing when the phone asks for reduced motion.
 * The colours are the scene's own light (warm whites by day, cool and dim by night), not UI tokens.
 */
@Composable
fun SceneMotion(scene: String, dark: Boolean, modifier: Modifier = Modifier) {
    val movement = sceneMovement(scene) ?: return
    // Still in battery saver too: this redraws the screen every frame.
    if (reducedMotion() || com.iambishistha.omanote.ui.theme.LocalPowerSave.current) return
    // Northern lights: moving curtains where the phone runs them well, else the still painting.
    if (movement == SceneMovement.AURORA) { AuroraCurtains(dark, modifier); return }
    val t = rememberInfiniteTransition(label = "scene-motion")
    // Only the one cycle this scene uses.
    val (ms, easing, repeat) = when (movement) {
        SceneMovement.MIST -> Triple(60_000, FastOutSlowInEasing, RepeatMode.Reverse)
        SceneMovement.LIGHT_BAND -> Triple(100_000, LinearEasing, RepeatMode.Restart)
        SceneMovement.REFLECTION -> Triple(12_000, FastOutSlowInEasing, RepeatMode.Reverse)
        SceneMovement.STARS -> Triple(9_000, LinearEasing, RepeatMode.Restart)
        SceneMovement.AURORA -> Triple(20_000, FastOutSlowInEasing, RepeatMode.Reverse)
    }
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = easing), repeat), label = "scene-cycle")
    val stars = remember { val r = Random(11); List(40) { Triple(r.nextFloat(), r.nextFloat() * 0.55f, r.nextFloat()) } }
    // Its own layer, so each frame redraws only this overlay, not the painting and texture under it.
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        when (movement) {
            SceneMovement.MIST -> mist(p, dark)
            SceneMovement.LIGHT_BAND -> lightBand(p, dark)
            SceneMovement.REFLECTION -> reflection(p, dark)
            SceneMovement.STARS -> for ((x, y, phase) in stars) {
                drawCircle(Color.White.copy(alpha = starAlpha(p, phase) * if (dark) 1f else 0.8f), radius = 1.2f * density, center = Offset(x * size.width, paintingY(y, size.width, size.height)))
            }
            SceneMovement.AURORA -> Unit
        }
    }
}

/** A painting line ([fraction] down the tall painting) on this canvas. */
private fun DrawScope.py(fraction: Float) = paintingY(fraction, size.width, size.height)

private fun DrawScope.mist(p: Float, dark: Boolean) {
    val c = if (dark) Color(0x73786496) else Color(0x8CFFF4EC)
    val shift = (p - 0.5f) * 0.24f * size.width
    val centreY = py(0.67f)
    // Two soft blobs squashed into a band (an ellipse that fades to nothing inside it), drifting sideways.
    for ((x, r) in listOf(0.3f to 0.45f, 0.75f to 0.38f)) {
        val centre = Offset(size.width * x + shift, centreY)
        val radius = size.width * r
        withTransform({ scale(1f, 0.18f, pivot = centre) }) {
            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), center = centre, radius = radius), radius = radius, center = centre)
        }
    }
}

private fun DrawScope.lightBand(p: Float, dark: Boolean) {
    val c = if (dark) Color(0x1FC8E1D7) else Color(0x38FFF8D6)
    val x = -size.width + p * size.width * 3f
    val top = py(0.6f)
    drawRect(Brush.linearGradient(listOf(Color.Transparent, c, Color.Transparent), start = Offset(x, 0f), end = Offset(x + size.width, size.height * 0.2f)), Offset(0f, top), Size(size.width, size.height - top))
}

private fun DrawScope.reflection(p: Float, dark: Boolean) {
    val c = (if (dark) Color(0xFFDC8C82) else Color(0xFFFFD6AA)).copy(alpha = (0.2f + 0.8f * p) * if (dark) 0.32f else 0.55f)
    val horizon = py(0.64f)
    drawRect(Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(size.width / 2, horizon), radius = size.width * 0.3f), Offset(0f, horizon), Size(size.width, size.height - horizon))
}

/**
 * A star's brightness at [twinkle] (0..1 of the shared loop) and its [phase]: each star runs a whole
 * number of cycles per loop, so the loop wraps without a jump and the stars stay out of step.
 */
internal fun starAlpha(twinkle: Float, phase: Float): Float {
    val cycles = 1 + (phase * 3).toInt()
    return 0.1f + 0.9f * (0.5f + 0.5f * kotlin.math.sin(2 * Math.PI.toFloat() * (cycles * twinkle + phase)))
}

/**
 * Where a line [fraction] of the way down the tall painting lands on a [width]×[height] screen: the
 * backdrop crops the painting to fill and anchors it at the bottom, so the movement follows it.
 */
internal fun paintingY(fraction: Float, width: Float, height: Float): Float {
    val scale = maxOf(width / SceneFrame.Tall.width, height / SceneFrame.Tall.height)
    val paintH = SceneFrame.Tall.height * scale
    return height - (1f - fraction) * paintH
}

/** The northern-lights curtains (an Android 13+ shader); the desktop draws none yet. */
@androidx.compose.runtime.Composable
internal expect fun AuroraCurtains(dark: Boolean, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, topFraction: Float = 0.18f, hemFraction: Float = 0.535f)
