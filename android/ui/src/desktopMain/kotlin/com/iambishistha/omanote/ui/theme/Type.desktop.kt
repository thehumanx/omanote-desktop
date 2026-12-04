package com.iambishistha.omanote.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

/** A font from the app's font resources (ui/src/androidMain/res/font, on the desktop classpath). */
private fun font(name: String, weight: FontWeight) =
    Font(name, FontFamily::class.java.getResourceAsStream("/font/$name.ttf")!!.use { it.readBytes() }, weight)

actual val Lato: FontFamily = FontFamily(
    font("lato_regular", FontWeight.Normal),
    font("lato_bold", FontWeight.Bold),
    font("lato_black", FontWeight.Black),
)

actual val Solway: FontFamily = FontFamily(
    font("solway_regular", FontWeight.Normal),
    font("solway_medium", FontWeight.Medium),
    font("solway_bold", FontWeight.Bold),
)
