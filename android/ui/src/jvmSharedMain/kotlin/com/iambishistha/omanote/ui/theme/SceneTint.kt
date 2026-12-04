package com.iambishistha.omanote.ui.theme

import androidx.compose.ui.graphics.Color
import com.iambishistha.omanote.ui.scene.SCENE_COLOURS
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** How much of the scene's own colour the dark surfaces take (spec 2026-11-17-android-scene-tinted-dark-surfaces-design). */
const val SCENE_TINT = 0.48f

private fun lin(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
private fun gam(c: Float): Float = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f

/** [c] as OKLCH: lightness 0..1, chroma, hue in degrees. */
fun oklch(c: Color): Triple<Float, Float, Float> {
    val r = lin(c.red); val g = lin(c.green); val b = lin(c.blue)
    val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
    val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
    val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
    val bigL = 0.2104542553f * l + 0.793617785f * m - 0.0040720468f * s
    val a = 1.9779984951f * l - 2.428592205f * m + 0.4505937099f * s
    val bb = 0.0259040371f * l + 0.7827717662f * m - 0.808675766f * s
    val h = (Math.toDegrees(atan2(bb, a).toDouble()).toFloat() + 360f) % 360f
    return Triple(bigL, hypot(a, bb), h)
}

/** An opaque sRGB colour from OKLCH, clamped into gamut. */
fun fromOklch(l: Float, c: Float, hDeg: Float, alpha: Float = 1f): Color {
    val h = Math.toRadians(hDeg.toDouble())
    val a = c * cos(h).toFloat()
    val b = c * sin(h).toFloat()
    val l_ = (l + 0.3963377774f * a + 0.2158037573f * b).pow(3)
    val m_ = (l - 0.1055613458f * a - 0.0638541728f * b).pow(3)
    val s_ = (l - 0.0894841775f * a - 1.291485548f * b).pow(3)
    val r = 4.0767416621f * l_ - 3.3077115913f * m_ + 0.2309699292f * s_
    val g = -1.2684380046f * l_ + 2.6097574011f * m_ - 0.3413193965f * s_
    val bl = -0.0041960863f * l_ - 0.7034186147f * m_ + 1.707614701f * s_
    return Color(gam(r).coerceIn(0f, 1f), gam(g).coerceIn(0f, 1f), gam(bl).coerceIn(0f, 1f), alpha)
}

/** [neutral] at its own lightness (and alpha), with [scene]'s hue at [SCENE_TINT] of its chroma. */
private fun tint(neutral: Color, scene: Color): Color {
    val (l) = oklch(neutral)
    val (_, c, h) = oklch(scene)
    return fromOklch(l, c * SCENE_TINT, h, neutral.alpha)
}

/**
 * The dark palette for [scene]: today's surfaces re-hued toward the painting's own darkest colour,
 * so sheets, dialogs and the composer belong to the sky behind them. Lightness is kept, so every
 * contrast stays as it was; text, folder and danger colours are untouched. "none" (and an unknown
 * scene) keeps the neutral greys.
 */
fun sceneDarkColors(scene: String): OmanoteColors {
    val sky = SCENE_COLOURS[scene]?.second ?: return DarkColors
    val d = DarkColors
    return d.copy(
        canvas = tint(d.canvas, sky),
        surface = tint(d.surface, sky),
        surfaceRaised = tint(d.surfaceRaised, sky),
        surfaceMuted = tint(d.surfaceMuted, sky),
        surfaceHover = tint(d.surfaceHover, sky),
        line = tint(d.line, sky),
        navActive = tint(d.navActive, sky),
        navActiveBorder = tint(d.navActiveBorder, sky),
    )
}
