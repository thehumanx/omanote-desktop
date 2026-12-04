package com.iambishistha.omanote.ui.scene

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
import android.util.LruCache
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


/** Whether the device asks for reduced motion (animations turned off in developer or accessibility settings). */
@Composable
actual fun reducedMotion(): Boolean {
    val context = LocalContext.current
    return remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

private val grainTileCache = java.util.concurrent.atomic.AtomicReference<Bitmap?>(null)

/**
 * The grain tile, one texel per device pixel: white where [grainValue] is above zero, black below,
 * each as opaque as it is far from zero. Large enough (384px) that a fine, dense texture shows no
 * repeat; drawn 1:1 and unfiltered so the specks stay crisp.
 */
fun grainTile(): Bitmap = grainTileCache.get() ?: run {
    val n = GRAIN_TILE_PX
    val noise = Turbulence()
    val pixels = IntArray(n * n)
    for (py in 0 until n) for (px in 0 until n) {
        val v = grainValue(noise, px + 0.5, py + 0.5)
        val alpha = (kotlin.math.abs(v) * 255 + 0.5).toInt().coerceIn(0, 255)
        pixels[py * n + px] = (alpha shl 24) or (if (v >= 0) 0xFFFFFF else 0x000000)
    }
    Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).also { grainTileCache.compareAndSet(null, it) }
}


/**
 * Decoded paintings, keyed by drawable and sample size, up to 24MB: the scene on screen, its other
 * theme or orientation, and the picker's tiles, without decoding them again.
 */
private val paintings = object : LruCache<Long, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
}

/**
 * One background scene (SceneBackdrop.tsx): a still painting baked by npm run bake:scenes, under
 * the texture. The scene's own colour fills it until the painting is decoded, off the main thread
 * at the size the box needs (a phone gets ~10MB rather than the full frame's ~14MB). The painting covers the box
 * anchored at the bottom, so any crop comes off the top of the sky. [thumb] is the picker's tile.
 * Draws nothing for an unknown or retired scene.
 */
@Composable
actual fun SceneBackdrop(scene: String, dark: Boolean, modifier: Modifier, thumb: Boolean, grain: String, texture: String) {
    val fill = SCENE_COLOURS[scene] ?: return
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val frame = if (thumb) SceneFrame.Tall else sceneFrameFor(landscape)
    val res = sceneDrawable(scene, dark, frame) ?: return
    val level = if (thumb) "subtle" else grain
    val context = LocalContext.current
    BoxWithConstraints(
        modifier.fillMaxSize().clipToBounds().textureEffect(texture, level, dark).background(if (dark) fill.second else fill.first).testTag("scene-backdrop"),
    ) {
        val metrics = context.resources.displayMetrics
        val w = if (constraints.hasBoundedWidth) constraints.maxWidth else metrics.widthPixels
        val h = if (constraints.hasBoundedHeight) constraints.maxHeight else metrics.heightPixels
        val (targetW, _) = decodedSizeFor(frame, w, h)
        val key = (res.toLong() shl 16) or targetW.toLong()
        // Keyed on the painting and its size: a new scene, theme or box starts from the cache or the
        // fill colour, never the previous painting.
        val painting by produceState<Bitmap?>(paintings.get(key), key) {
            value = paintings.get(key) ?: withContext(Dispatchers.IO) {
                runCatching {
                    // Subsample by a power of two first (cheap), then scale to the exact width.
                    val sample = sampleSizeFor(frame, w, h)
                    BitmapFactory.decodeResource(
                        context.resources,
                        res,
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inScaled = true
                            inDensity = frame.width / sample
                            inTargetDensity = targetW
                        },
                    )
                }.getOrNull()
            }?.also { paintings.put(key, it) }
        }
        painting?.let { bitmap ->
            androidx.compose.runtime.SideEffect { if (!thumb) ScenePainted.painted.value = true }
            val image = remember(bitmap) { bitmap.asImageBitmap() }
            Image(image, contentDescription = null, modifier = Modifier.fillMaxSize().testTag("scene-painting:$res"), contentScale = ContentScale.Crop, alignment = Alignment.BottomCenter)
        }
        GrainSpecks(texture, level)
    }
}

/**
 * Grain's fallback where its shader can't run (before Android 13): a light layer of light and
 * dark specks over the backdrop. Paper and halftone have no fallback.
 */
@Composable
actual fun GrainSpecks(texture: String, level: String) {
    val strength = grainStrength(level)
    if (texture != "grain" || strength <= 0f || textureCompiles("grain")) return
    // The tile takes a moment to build, so it's made off the main thread and the grain
    // appears just after the backdrop; the first frame never waits for it.
    val tile by produceState(grainTileCache.get()) {
        if (value == null) value = withContext(Dispatchers.Default) { grainTile() }
    }
    tile?.let { bitmap ->
        Canvas(Modifier.fillMaxSize()) {
            val shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            val paint = Paint().apply { this.shader = shader; alpha = (strength * 255).toInt(); isFilterBitmap = false; isDither = false }
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
        }
    }
}

