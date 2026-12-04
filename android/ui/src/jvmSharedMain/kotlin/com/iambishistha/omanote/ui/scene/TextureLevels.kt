package com.iambishistha.omanote.ui.scene

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The textures, in the order Settings offers them; Plain draws none. */
val TEXTURE_LABELS = listOf("plain" to "Plain", "grain" to "Grain", "paper" to "Paper", "halftone" to "Halftone")

/** How far grain scatters the backdrop's pixels: a few dp, so edges break up but shapes stay put. */
fun grainScatter(level: String): Dp = when (level) {
    "off" -> 0.dp
    "faint" -> 2.dp
    else -> 4.dp
}

/** How far a texture lightens or darkens the colour under it, for each strength. */
fun textureAmount(texture: String, level: String): Float = when {
    texture == "plain" || level == "off" -> 0f
    level == "faint" -> when (texture) { "paper" -> 0.04f; "halftone" -> 0.06f; else -> 0.035f }
    else -> when (texture) { "paper" -> 0.07f; "halftone" -> 0.10f; else -> 0.06f }
}

/** [texture]'s shader can run here (Android 13+ and it compiles; never on desktop yet). */
expect fun textureCompiles(texture: String): Boolean

/** Draws what this modifies (the scene, or the plain canvas) with [texture] at [level]. */
@Composable
expect fun Modifier.textureEffect(texture: String, level: String, dark: Boolean): Modifier
