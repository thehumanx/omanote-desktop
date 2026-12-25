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
        bodyLarge = TextStyle(fontFamily = body, fontSize = 16.sp, lineHeight = 24.sp),
        bodyMedium = TextStyle(fontFamily = body, fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontFamily = body, fontSize = 12.sp, lineHeight = 16.sp),
        titleLarge = base.titleLarge.copy(fontFamily = body, fontWeight = FontWeight.Black),
        titleMedium = base.titleMedium.copy(fontFamily = body, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontFamily = body, fontWeight = FontWeight.Bold),
        headlineLarge = base.headlineLarge.copy(fontFamily = Solway),
        headlineMedium = base.headlineMedium.copy(fontFamily = Solway),
        headlineSmall = base.headlineSmall.copy(fontFamily = Solway),
        labelLarge = base.labelLarge.copy(fontFamily = body),
        labelMedium = base.labelMedium.copy(fontFamily = body),
        labelSmall = base.labelSmall.copy(fontFamily = body),
    )
}

val OmanoteTypography = omanoteTypography()

