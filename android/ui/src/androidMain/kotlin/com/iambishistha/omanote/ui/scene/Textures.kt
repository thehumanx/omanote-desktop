package com.iambishistha.omanote.ui.scene

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The backdrop's textures (spec: 2026-11-14-android-textures-design.md). Like paper.design's
 * shaders and gradients.studio's grain, each one changes the backdrop's own pixels instead of
 * lying over them, so the scene keeps its colours and shapes. Each is an Android 13+ shader,
 * rendered once (nothing on the backdrop moves).
 */

private val compiled = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

/** Android 13+ and [texture]'s shader compiles on this phone (checked once each). */
actual fun textureCompiles(texture: String): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        compiled.getOrPut(texture) { runCatching { android.graphics.RuntimeShader(textureSource(texture)) }.isSuccess }

/** Draws what this modifies (the scene, or the plain canvas) with [texture] at [level]. */
@Composable
actual fun Modifier.textureEffect(texture: String, level: String, dark: Boolean): Modifier {
    val amount = textureAmount(texture, level)
    if (amount <= 0f || !textureCompiles(texture)) return this
    val density = LocalDensity.current
    val scatterPx = with(density) { grainScatter(level).toPx() }
    val cellPx = with(density) { HALFTONE_CELL.toPx() }
    val unitPx = with(density) { PAPER_UNIT.toPx() }
    val src = textureSource(texture)
    return this.graphicsLayer {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@graphicsLayer
        val shader = android.graphics.RuntimeShader(src)
        // A uniform the compiler dropped as unused would throw; skip it rather than lose the texture.
        fun set(name: String, vararg v: Float) { runCatching { shader.setFloatUniform(name, v) } }
        set("amount", amount)
        set("size", size.width, size.height)
        set("dark", if (dark) 1f else 0f)
        when (texture) {
            "paper" -> set("unit", unitPx)
            "halftone" -> set("cell", cellPx)
            else -> set("scatter", scatterPx)
        }
        renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}
