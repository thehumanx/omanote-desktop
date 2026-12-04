package com.iambishistha.omanote.ui.scene

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


/**
 * How strongly the fallback speck layer (before Android 13: light and dark specks around zero)
 * shows for each Grain setting. Kept light, since a layer over the scene reads as dots.
 */
fun grainStrength(grain: String): Float = when (grain) {
    "off" -> 0f
    "faint" -> 0.06f
    else -> 0.10f
}


/**
 * One grain pixel at device pixel ([x], [y]), from -1 (a dark speck) to 1 (a light one), around 0.
 * Film grain both lightens and darkens and averages out to nothing, so it adds texture without the
 * grey haze a one-sided speck layer lays over the scene. Three octaves of fractal noise with
 * clumps about two device pixels across keep it fine, continuous and a little organic (neighbours
 * agree about a third of the time, as film's do), stitched so the tile repeats seamlessly.
 */
fun grainValue(noise: Turbulence, x: Double, y: Double): Double =
    (noise.fractalSum(0, x, y, GRAIN_FREQUENCY, 3, GRAIN_TILE_PX.toDouble(), GRAIN_TILE_PX.toDouble()) * GRAIN_GAIN).coerceIn(-1.0, 1.0)


const val GRAIN_TILE_PX = 384
private const val GRAIN_FREQUENCY = 0.45
private const val GRAIN_GAIN = 1.8

/** Whether the device asks for reduced motion (animations turned off in developer or accessibility settings). */
@Composable
expect fun reducedMotion(): Boolean

/**
 * The scene's painting, cropped to cover, with its grain: the phone decodes it from its own
 * resources at the size it needs; the desktop reads the same files.
 */
@Composable
expect fun SceneBackdrop(scene: String, dark: Boolean, modifier: Modifier = Modifier, thumb: Boolean = false, grain: String = "subtle", texture: String = "grain")

/** The grain as specks over the scene, where the grain shader can't run. */
@Composable
expect fun GrainSpecks(texture: String, level: String)

/**
 * The page's backdrop when a texture is on but no scene is: the canvas colour, textured. People
 * who want a tactile page without a picture get one; cards and menus keep their plain look.
 */
@Composable
fun PlainBackdrop(dark: Boolean, texture: String, level: String, modifier: Modifier = Modifier) {
    if (level == "off") return
    Box(modifier.fillMaxSize().clipToBounds().textureEffect(texture, level, dark).background(com.iambishistha.omanote.ui.theme.LocalBaseColors.current.canvas).testTag("plain-backdrop")) {
        GrainSpecks(texture, level)
    }
}

/** Whether a full-size painting has been drawn yet: the first run's splash and Welcome wait for it. */
object ScenePainted {
    val painted = kotlinx.coroutines.flow.MutableStateFlow(false)
}
