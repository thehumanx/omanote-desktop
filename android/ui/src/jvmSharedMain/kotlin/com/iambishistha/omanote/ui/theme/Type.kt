package com.iambishistha.omanote.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** `--app-font-family` on the web (Lato, from the app's font resources). */
expect val Lato: FontFamily

/** `--app-font-family-serif` on the web (Solway). */
expect val Solway: FontFamily

private val base = Typography()

/** The body font for the Typography setting: Solway for "serif", Lato otherwise. */
fun bodyFont(fontFamily: String): FontFamily = if (fontFamily == "serif") Solway else Lato

/** The headings' font (`--app-heading-font-family`): Solway for "serif" and "both", Lato for "sans". */
fun titleFont(fontFamily: String): FontFamily = if (fontFamily == "sans") Lato else Solway

/** What large headings (a section's name, the canvas's day, Settings' groups) are set in. */
val LocalTitleFont = androidx.compose.runtime.staticCompositionLocalOf { Lato }

fun omanoteTypography(fontFamily: String = "sans"): Typography {
    val body = bodyFont(fontFamily)
    return Typography(
        bodyLarge = TextStyle(fontFamily = body, fontSize = 16.sp, lineHeight = 24.sp).centredOnDesktop(),
        bodyMedium = TextStyle(fontFamily = body, fontSize = 14.sp, lineHeight = 20.sp).centredOnDesktop(),
        bodySmall = TextStyle(fontFamily = body, fontSize = 12.sp, lineHeight = 16.sp).centredOnDesktop(),
        titleLarge = base.titleLarge.copy(fontFamily = body, fontWeight = FontWeight.Black).centredOnDesktop(),
        titleMedium = base.titleMedium.copy(fontFamily = body, fontWeight = FontWeight.Bold).centredOnDesktop(),
        titleSmall = base.titleSmall.copy(fontFamily = body, fontWeight = FontWeight.Bold).centredOnDesktop(),
        headlineLarge = base.headlineLarge.copy(fontFamily = Solway).centredOnDesktop(),
        headlineMedium = base.headlineMedium.copy(fontFamily = Solway).centredOnDesktop(),
        headlineSmall = base.headlineSmall.copy(fontFamily = Solway).centredOnDesktop(),
        labelLarge = base.labelLarge.copy(fontFamily = body).centredOnDesktop(),
        labelMedium = base.labelMedium.copy(fontFamily = body).centredOnDesktop(),
        labelSmall = base.labelSmall.copy(fontFamily = body).centredOnDesktop(),
    )
}

val OmanoteTypography = omanoteTypography()

/**
 * Desktop's text sits its letters a little lower than Android's does (Skia places Lato by its own
 * metrics), so labels looked low beside their icons and inside pills. On desktop the letters are
 * raised by a tenth of their size; nothing else moves, and the phone is untouched.
 */
private fun TextStyle.centredOnDesktop(): TextStyle =
    if (!com.iambishistha.omanote.platform.isDesktop) this
    else copy(baselineShift = androidx.compose.ui.text.style.BaselineShift(DESKTOP_TEXT_LIFT))

/** How far desktop text is raised, as a fraction of its size. */
internal const val DESKTOP_TEXT_LIFT = -0.2f
