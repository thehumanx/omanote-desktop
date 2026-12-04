package com.iambishistha.omanote.ui.scene

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer



private var compiles: Boolean? = null

/** Whether this phone can run the curtains: Android 13+, and the shader builds. */
private fun auroraCompiles(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        (compiles ?: runCatching { android.graphics.RuntimeShader(AURORA_SRC) }.isSuccess.also { compiles = it })

/** A phone that dropped frames running the curtains: it keeps the still painting for the rest of the run. */
private var tooSlow = false

/**
 * The curtains over the Northern lights painting, between painting lines [topFraction] and
 * [hemFraction]. Where they can't run well (no shader support before Android 13, a shader the
 * phone won't build, or a phone too slow to keep them smooth) nothing is drawn: the painting
 * stays still.
 */
@Composable
internal actual fun AuroraCurtains(dark: Boolean, modifier: Modifier, topFraction: Float, hemFraction: Float) {
    if (tooSlow || !auroraCompiles() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val shader = remember { android.graphics.RuntimeShader(AURORA_SRC) }
    val brush = remember(shader) { ShaderBrush(shader) }
    val seconds = remember { mutableFloatStateOf(0f) }
    val slow = remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // The infinite-animation clock: tests and the system's animation policy can pause it.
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
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("top", paintingY(topFraction, size.width, size.height))
        shader.setFloatUniform("base", paintingY(hemFraction, size.width, size.height))
        shader.setFloatUniform("t", seconds.floatValue)
        shader.setFloatUniform("strength", if (dark) 0.75f else 0.55f)
        drawRect(brush)
    }
}
