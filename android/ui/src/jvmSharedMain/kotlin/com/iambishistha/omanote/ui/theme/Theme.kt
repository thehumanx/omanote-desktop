package com.iambishistha.omanote.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Tailwind's `bg-x/40`: the colour at [fraction] of its own opacity. `copy(alpha = …)` replaces
 * the alpha instead, which turns a scene's faint ink wash into a dark block.
 */
fun Color.fade(fraction: Float): Color = copy(alpha = alpha * fraction)

/** The web's brand green (`brandCta` in src/design-system/tokens.ts; not a CSS variable, so not generated). */
val BrandCta = Color(0xFF578910)

/**
 * Every outer surface's corners on the phone: cards, panels, dialogs, drawers, menus, toasts, the
 * composer. What sits inside one steps down to 8dp (buttons, rows, thumbnails).
 */
val SurfaceRadius = Radius.xl

val LocalOmanoteColors = staticCompositionLocalOf { LightColors }

/** True under the dark palette; for the few colours (hashtags) that aren't tokens. */
val LocalDarkTheme = staticCompositionLocalOf { false }

/** The palette before any scene adjustments, for overlays (menus, sheets, dialogs) that stay near-solid. */
val LocalBaseColors = staticCompositionLocalOf { LightColors }

/** True while a background scene is on. */
val LocalSceneOn = staticCompositionLocalOf { false }

/**
 * `:root[data-scene]` from src/index.css: under a scene, page fills clear, cards become frosted glass
 * (translucent white in light, translucent dark fills in dark) and lines become translucent ink.
 * Text keeps its plain tokens, except: faint text takes the muted ink in both themes, the muted ink
 * darkens a step in light, and the info blue darkens in light (see below). Measured on every scene
 * (docs/archive/a11y-2026-12-14.md): each keeps 4.5:1 against the worst 5% of the painting behind it.
 */
fun sceneColors(base: OmanoteColors, dark: Boolean): OmanoteColors {
    val ink = base.ink
    return if (dark) {
        base.copy(
            canvas = Color.Transparent,
            surface = base.surface.copy(alpha = 0.55f),
            surfaceRaised = base.surfaceRaised.copy(alpha = 0.55f),
            surfaceMuted = base.surfaceMuted.copy(alpha = 0.55f),
            surfaceHover = ink.copy(alpha = 0.08f),
            line = ink.copy(alpha = 0.1f),
            lineStrong = ink.copy(alpha = 0.2f),
            // Faint grey straight on a painting fell to 2.7:1 (Calm morning); the muted ink holds 4.7.
            inkFaint = base.inkMuted,
        )
    } else {
        base.copy(
            canvas = Color.Transparent,
            surface = base.surface.copy(alpha = 0.78f),
            surfaceRaised = base.surfaceRaised.copy(alpha = 0.78f),
            // A wash of ink: the light grey vanished on a pale painting (a folder's icon box, a chip).
            surfaceMuted = ink.copy(alpha = 0.08f),
            surfaceHover = ink.copy(alpha = 0.09f),
            line = ink.copy(alpha = 0.08f),
            lineStrong = ink.copy(alpha = 0.16f),
            // Straight on a light painting, faint grey and the info blue fall to about 3:1, and even
            // the muted ink to 4.2:1 (Northern lights). Muted darkens 15% toward ink, faint takes it,
            // and the blue darkens, so dates, counts and due times stay readable.
            inkMuted = androidx.compose.ui.graphics.lerp(base.inkMuted, ink, 0.15f),
            inkFaint = androidx.compose.ui.graphics.lerp(base.inkMuted, ink, 0.15f),
            infoInk = androidx.compose.ui.graphics.lerp(base.infoInk, ink, 0.3f),
        )
    }
}

/**
 * The example text in an empty field, quieter than anything written there. Fields sit on cards of
 * their own, so it doesn't take [OmanoteColors.inkFaint], which a scene darkens for text straight on
 * the painting: that made an empty composer look filled in.
 */
val OmanoteColors.placeholder: Color get() = ink.copy(alpha = 0.5f)

/** [placeholder] for an empty title: large bold type carries far more ink, so it goes fainter to look as quiet. */
val OmanoteColors.titlePlaceholder: Color get() = ink.copy(alpha = 0.32f)

/**
 * What dialogs, menus and sheets use: the plain surfaces, fully opaque, so a busy scene never reads
 * through them.
 */
fun overlayColors(base: OmanoteColors, dark: Boolean, scene: Boolean = true): OmanoteColors {
    val under = if (scene) sceneColors(base, dark) else base
    return under.copy(surface = base.surface, surfaceRaised = base.surfaceRaised, surfaceMuted = base.surfaceMuted)
}

/**
 * What's open beside the screen, on its raised fill (the colour of an open folder): the quiet grey
 * and the lines are that same colour in dark, and faint text falls under 4.5:1 on it in light, so
 * the grey and the lines become washes of ink and the faint text darkens a step.
 */
fun paneColors(colors: OmanoteColors, scene: Boolean): OmanoteColors {
    val washed = colors.copy(surfaceMuted = colors.ink.copy(alpha = 0.08f))
    // Over a scene the lines and faint text are already set for it.
    if (scene) return washed
    return washed.copy(line = colors.ink.copy(alpha = 0.1f), inkFaint = androidx.compose.ui.graphics.lerp(colors.inkFaint, colors.inkMuted, 0.4f))
}

/** `.app-frost` chrome (bottom nav, close buttons): the plain surface at 54% (42% in dark). */
fun chromeColors(base: OmanoteColors, dark: Boolean): OmanoteColors {
    val scene = sceneColors(base, dark)
    val a = if (dark) 0.42f else 0.54f
    return scene.copy(surface = base.surface.copy(alpha = a), surfaceRaised = base.surfaceRaised.copy(alpha = a), surfaceMuted = base.surfaceMuted.copy(alpha = a))
}

/** Wrap floating chrome's content: frosted surfaces under a scene, unchanged otherwise. */
@Composable
fun ChromeColors(content: @Composable () -> Unit) {
    if (!LocalSceneOn.current) return content()
    // Battery saver: no frost to carry a see-through fill, so floating chrome goes opaque.
    val colors = if (LocalPowerSave.current) overlayColors(LocalBaseColors.current, LocalDarkTheme.current) else chromeColors(LocalBaseColors.current, LocalDarkTheme.current)
    CompositionLocalProvider(LocalOmanoteColors provides colors, content = content)
}

/** Wrap an overlay's content: opaque surfaces; under a scene, the scene's lines too. */
@Composable
fun OverlayColors(content: @Composable () -> Unit) {
    if (!LocalSceneOn.current) return content()
    CompositionLocalProvider(LocalOmanoteColors provides overlayColors(LocalBaseColors.current, LocalDarkTheme.current), content = content)
}

/** omanote's look: the web's tokens, plus a Material scheme built from them so plain Material components match. */
@Composable
fun OmanoteTheme(dark: Boolean = isSystemInDarkTheme(), scene: Boolean = false, fontFamily: String = "sans", textured: Boolean = false, sceneId: String = "none", content: @Composable () -> Unit) {
    // Dark surfaces take the background scene's own hue (spec 2026-11-17-android-scene-tinted-dark-surfaces-design).
    val base = if (dark) remember(sceneId) { sceneDarkColors(sceneId) } else LightColors
    // A texture with no scene: the page's canvas clears over the textured plain backdrop, and
    // everything else keeps its plain look.
    val colors = if (scene) sceneColors(base, dark) else if (textured) base.copy(canvas = Color.Transparent) else base
    val scheme = if (dark) {
        darkColorScheme(
            primary = BrandCta, onPrimary = Color.White,
            surface = colors.surface, onSurface = colors.ink,
            // Material's own dialogs (the editor's link prompt) sit on omanote's raised surface, not a tinted one.
            surfaceContainerHigh = base.surfaceRaised, surfaceContainer = base.surfaceRaised, surfaceContainerHighest = base.surfaceRaised,
            onSurfaceVariant = colors.inkMuted,
            background = colors.canvas, onBackground = colors.ink,
            outline = colors.line,
            // No tonal tint: Material would mix the brand green into every raised surface.
            surfaceTint = colors.surface,
        )
    } else {
        lightColorScheme(
            primary = BrandCta, onPrimary = Color.White,
            surface = colors.surface, onSurface = colors.ink,
            // Material's own dialogs (the editor's link prompt) sit on omanote's raised surface, not a tinted one.
            surfaceContainerHigh = base.surfaceRaised, surfaceContainer = base.surfaceRaised, surfaceContainerHighest = base.surfaceRaised,
            onSurfaceVariant = colors.inkMuted,
            background = colors.canvas, onBackground = colors.ink,
            outline = colors.line,
            // No tonal tint: Material would mix the brand green into every raised surface.
            surfaceTint = colors.surface,
        )
    }
    CompositionLocalProvider(LocalOmanoteColors provides colors, LocalBaseColors provides base, LocalSceneOn provides scene, LocalSceneId provides (if (scene) sceneId else "none"), LocalDarkTheme provides dark, LocalPowerSave provides rememberPowerSave()) {
        MaterialTheme(colorScheme = scheme, typography = if (fontFamily == "sans") OmanoteTypography else omanoteTypography(fontFamily)) {
            // Rounded press wash everywhere, in place of Material's square ripple.
            CompositionLocalProvider(LocalIndication provides RoundedPress, LocalTitleFont provides titleFont(fontFamily), content = content)
        }
    }
}

object Omanote {
    val colors: OmanoteColors
        @Composable get() = LocalOmanoteColors.current

    val dark: Boolean
        @Composable get() = LocalDarkTheme.current
}
