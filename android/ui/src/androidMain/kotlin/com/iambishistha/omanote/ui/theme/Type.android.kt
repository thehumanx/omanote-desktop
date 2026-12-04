package com.iambishistha.omanote.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.iambishistha.omanote.ui.R

/** `--app-font-family` on the web. */
actual val Lato: FontFamily = FontFamily(
    Font(R.font.lato_regular, FontWeight.Normal),
    Font(R.font.lato_bold, FontWeight.Bold),
    Font(R.font.lato_black, FontWeight.Black),
)

/** `--app-font-family-serif` on the web. */
actual val Solway: FontFamily = FontFamily(
    Font(R.font.solway_regular, FontWeight.Normal),
    Font(R.font.solway_medium, FontWeight.Medium),
    Font(R.font.solway_bold, FontWeight.Bold),
)

