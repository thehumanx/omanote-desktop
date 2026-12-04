package com.iambishistha.omanote.desktop

import java.util.concurrent.TimeUnit

/**
 * How much the app should scale itself up, on top of what Java reports.
 *
 * Under Hyprland with a fractional scale (1.0667 on the owner's laptop), XWayland windows are drawn
 * at 1x and then stretched by the compositor, which blurs text. With Hyprland's
 * `xwayland { force_zero_scaling = true }` the window is left at real pixels instead, and the app
 * scales its own layout by the monitor's scale, so text is drawn sharp at the right size.
 * `OMANOTE_SCALE` overrides this.
 */
fun extraUiScale(env: (String) -> String? = System::getenv, run: (List<String>) -> String? = ::runQuietly): Float {
    env("OMANOTE_SCALE")?.toFloatOrNull()?.takeIf { it in 0.5f..4f }?.let { return it }
    if (env("HYPRLAND_INSTANCE_SIGNATURE").isNullOrBlank()) return 1f
    val zero = run(listOf("hyprctl", "getoption", "xwayland:force_zero_scaling", "-j")) ?: return 1f
    if (!Regex("\"int\"\\s*:\\s*1").containsMatchIn(zero)) return 1f
    val monitors = run(listOf("hyprctl", "monitors", "-j")) ?: return 1f
    // The focused monitor's scale; the first one when none says it's focused.
    val blocks = monitors.split("\"id\"").drop(1)
    val block = blocks.firstOrNull { Regex("\"focused\"\\s*:\\s*true").containsMatchIn(it) } ?: blocks.firstOrNull() ?: return 1f
    return Regex("\"scale\"\\s*:\\s*([0-9.]+)").find(block)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it in 0.5f..4f } ?: 1f
}

private fun runQuietly(cmd: List<String>): String? = runCatching {
    val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
    if (!p.waitFor(2, TimeUnit.SECONDS)) { p.destroyForcibly(); return null }
    p.inputStream.bufferedReader().readText()
}.getOrNull()
