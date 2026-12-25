package com.iambishistha.omanote.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.iambishistha.omanote.ui.scene.SCENE_COLOURS

/**
 * The sidebar's colours. Over a scene, where the backdrop can be blurred, the sidebar is frosted
 * glass that belongs to the painting (spec assets/2026-12-10-scene-nav-lab.html, option B): the
 * active row is a soft light chip with a hairline and a faint shadow in the scene's hue, hover a
 * lighter wash of the same glass, and in light the labels take the scene's deep hue instead of a
 * neutral black. Otherwise the plain surface and today's black pill, as before.
 */
data class NavColors(
    val surface: Color,
    val line: Color,
    val active: Color,
    val activeInk: Color,
    /** The chip's hairline; transparent where there's no chip edge. */
    val activeEdge: Color,
    /** The chip's soft drop, tinted by the scene; transparent for none. */
    val activeShadow: Color,
    val hover: Color,
    val ink: Color,
    val inkMuted: Color,
    val glass: Boolean,
)

/**
 * The desktop window's frame (spec 2026-12-11-zen-shell-design): one surface the sidebar sits on,
 * with each screen a rounded card on it. A touch darker than the cards in light, lighter in dark.
 */
fun frameColor(dark: Boolean): Color = if (dark) Color(0xFF151518) else Color(0xFFEDEDF0)

/** A card's colour on the frame where it isn't the canvas: the selected tab in the sidebar. */
fun frameTabColor(base: OmanoteColors, dark: Boolean): Color = if (dark) Color(0xFF27272B) else base.surface

fun navColors(base: OmanoteColors, dark: Boolean, sceneId: String, glass: Boolean): NavColors {
    // On the frame: the selected section is a raised tab, as a browser's selected tab.
    if (!glass) return NavColors(
        surface = frameColor(dark), line = Color.Transparent, active = frameTabColor(base, dark), activeInk = base.ink,
        activeEdge = if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f),
        activeShadow = Color.Black.copy(alpha = if (dark) 0.45f else 0.12f), hover = base.ink.copy(alpha = 0.05f),
        ink = base.ink, inkMuted = base.inkMuted, glass = false,
    )
    val glassWhite = if (dark) base.ink else base.surface
    if (dark) return NavColors(
        // The scene-tinted dark surface (sceneDarkColors), see-through over the blur.
        surface = base.surface.copy(alpha = 0.55f),
        line = glassWhite.copy(alpha = 0.08f),
        active = glassWhite.copy(alpha = 0.13f),
        activeInk = base.ink,
        activeEdge = glassWhite.copy(alpha = 0.12f),
        activeShadow = Color.Transparent,
        hover = glassWhite.copy(alpha = 0.06f),
        ink = base.ink,
        inkMuted = base.inkMuted,
        glass = true,
    )
    // Light: the scene's deep colour gives the hue; an unknown scene keeps neutral ink.
    val sky = SCENE_COLOURS[sceneId]?.second
    val (_, skyC, h) = sky?.let { oklch(it) } ?: Triple(0f, 0f, 0f)
    val c = if (sky == null) 0f else skyC.coerceAtLeast(0.03f)
    fun hued(l: Float, chroma: Float, fallback: Color, alpha: Float = 1f) = if (sky == null) fallback.copy(alpha = alpha) else fromOklch(l, chroma, h, alpha)
    return NavColors(
        surface = glassWhite.copy(alpha = 0.42f),
        line = glassWhite.copy(alpha = 0.55f),
        // Frosted in the scene's deep hue, as dark's chips are in its light one: the blurred painting
        // shows through, and on a pale one white on white couldn't be seen.
        active = hued(0.38f, c, base.ink, alpha = 0.20f),
        activeInk = hued(0.22f, c * 0.5f, base.ink),
        activeEdge = hued(0.38f, c, base.ink, alpha = 0.22f),
        activeShadow = Color.Transparent,
        hover = hued(0.38f, c, base.ink, alpha = 0.08f),
        ink = hued(0.22f, c * 0.4f, base.ink),
        inkMuted = hued(0.45f, c * 0.5f, base.inkMuted),
        glass = true,
    )
}

/**
 * The chosen row of a list on a screen (a folder, a Settings group): over a scene the sidebar's
 * frosted chip, so "selected" looks the same in both; else the muted surface.
 */
@Composable
fun selectedRowFill(): Color = if (LocalSceneOn.current) rememberNavColors().let { if (it.glass) it.active else Omanote.colors.surfaceMuted } else Omanote.colors.surfaceMuted

/** The scene's id, for colours that follow it (the sidebar's). "none" when no scene is on. */
val LocalSceneId = androidx.compose.runtime.staticCompositionLocalOf { "none" }

/** [navColors] for here: glass only with a scene on, a blurrable backdrop, and no battery saver. */
@Composable
fun rememberNavColors(): NavColors {
    val glass = LocalSceneOn.current && com.iambishistha.omanote.platform.canBlurBehind && !LocalPowerSave.current
    val base = LocalBaseColors.current
    val dark = LocalDarkTheme.current
    val sceneId = LocalSceneId.current
    // Without glass, the sidebar keeps the colours it is drawn with today (the scene's translucent ones included).
    val plain = Omanote.colors
    return androidx.compose.runtime.remember(base, dark, sceneId, glass, plain) { if (glass) navColors(base, dark, sceneId, true) else navColors(plain, dark, sceneId, false) }
}
