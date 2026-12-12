package com.iambishistha.omanote.ui.scene

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

// The desktop's scenes: the phone's own paintings (ui/src/androidMain/res/drawable-nodpi, on the
// desktop classpath), wide in a window, the small frame for picker thumbnails. The textures and
// the moving aurora are the phone's own shaders, run by Skia.

private val paintings = ConcurrentHashMap<String, ImageBitmap>()

private fun painting(scene: String, dark: Boolean, frame: String): ImageBitmap? {
    val path = "/drawable-nodpi/scene_${scene}_${if (dark) "dark" else "light"}_$frame.webp"
    return paintings[path] ?: SceneFrame::class.java.getResourceAsStream(path)?.use { input ->
        org.jetbrains.skia.Image.makeFromEncoded(input.readBytes()).toComposeImageBitmap()
    }?.also { paintings[path] = it }
}

@Composable
actual fun reducedMotion(): Boolean = false

@Composable
actual fun SceneBackdrop(scene: String, dark: Boolean, modifier: Modifier, thumb: Boolean, grain: String, texture: String) {
    val fill = SCENE_COLOURS[scene] ?: return
    val frame = if (thumb) "thumb" else "wide"
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().textureEffect(texture, if (thumb) "subtle" else grain, dark).background(if (dark) fill.second else fill.first).testTag("scene-backdrop")) {
        // A new scene or theme shows its own painting: the last one is never kept (produceState keeps
        // its value across key changes, so it's always replaced here, from the cache when it can be).
        val image by produceState<ImageBitmap?>(null, scene, dark, frame) {
            value = paintings["/drawable-nodpi/scene_${scene}_${if (dark) "dark" else "light"}_$frame.webp"]
                ?: withContext(Dispatchers.IO) { runCatching { painting(scene, dark, frame) }.getOrNull() }
        }
        image?.let {
            androidx.compose.runtime.SideEffect { if (!thumb) ScenePainted.painted.value = true }
            Image(it, contentDescription = null, modifier = Modifier.fillMaxSize().testTag("scene-painting:$scene-${if (dark) "dark" else "light"}"), contentScale = ContentScale.Crop, alignment = Alignment.BottomCenter)
        }
    }
}

@Composable
actual fun GrainSpecks(texture: String, level: String) = Unit // the grain shader runs here

private val effects = ConcurrentHashMap<String, org.jetbrains.skia.RuntimeEffect>()
private val failed = ConcurrentHashMap.newKeySet<String>()

/** The shader for [src], built once; null when Skia won't build it. */
private fun effect(src: String): org.jetbrains.skia.RuntimeEffect? {
    if (src in failed) return null
    return effects[src] ?: runCatching { org.jetbrains.skia.RuntimeEffect.makeForShader(src) }.getOrNull()?.also { effects[src] = it } ?: run { failed += src; null }
}

/** The phone's texture shaders, run by Skia (they're written in the language both share). */
actual fun textureCompiles(texture: String): Boolean = effect(textureSource(texture)) != null

@Composable
actual fun Modifier.textureEffect(texture: String, level: String, dark: Boolean): Modifier {
    val amount = textureAmount(texture, level)
    val runtime = if (amount > 0f) effect(textureSource(texture)) else null
    if (runtime == null) return this
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scatterPx = with(density) { grainScatter(level).toPx() }
    val cellPx = with(density) { HALFTONE_CELL.toPx() }
    val unitPx = with(density) { PAPER_UNIT.toPx() }
    return this.graphicsLayer {
        val builder = org.jetbrains.skia.RuntimeShaderBuilder(runtime)
        fun set(name: String, vararg v: Float) {
            runCatching { if (v.size == 1) builder.uniform(name, v[0]) else builder.uniform(name, v[0], v[1]) }
        }
        set("amount", amount)
        set("size", size.width, size.height)
        set("dark", if (dark) 1f else 0f)
        when (texture) {
            "paper" -> set("unit", unitPx)
            "halftone" -> set("cell", cellPx)
            else -> set("scatter", scatterPx)
        }
        renderEffect = org.jetbrains.skia.ImageFilter.makeRuntimeShader(builder, "content", null).asComposeRenderEffect()
    }
}

/** A window that dropped frames running the curtains keeps the still painting for the rest of the run. */
private var tooSlow = false

/** The phone's northern-lights curtains over the painting, moving, where the computer keeps them smooth. */
@Composable
internal actual fun AuroraCurtains(dark: Boolean, modifier: Modifier, topFraction: Float, hemFraction: Float) {
    val runtime = effect(AURORA_SRC)
    if (tooSlow || runtime == null) return
    val seconds = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val slow = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val start = androidx.compose.animation.core.withInfiniteAnimationFrameNanos { it }
        var last = start
        val frames = ArrayList<Float>(60)
        while (true) androidx.compose.animation.core.withInfiniteAnimationFrameNanos { now ->
            seconds.floatValue = (now - start) / 1_000_000_000f
            if (frames.size < 60) {
                frames += (now - last) / 1_000_000f
                if (curtainsTooSlow(frames)) { tooSlow = true; slow.value = true }
            }
            last = now
        }
    }
    if (slow.value) return
    androidx.compose.foundation.Canvas(modifier.fillMaxSize().graphicsLayer()) {
        val builder = org.jetbrains.skia.RuntimeShaderBuilder(runtime)
        builder.uniform("size", size.width, size.height)
        builder.uniform("top", paintingY(topFraction, size.width, size.height))
        builder.uniform("base", paintingY(hemFraction, size.width, size.height))
        builder.uniform("t", seconds.floatValue)
        builder.uniform("strength", if (dark) 0.75f else 0.55f)
        drawRect(androidx.compose.ui.graphics.ShaderBrush(builder.makeShader().asComposeShader()))
    }
}
