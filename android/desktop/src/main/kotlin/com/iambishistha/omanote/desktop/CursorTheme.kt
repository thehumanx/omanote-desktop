package com.iambishistha.omanote.desktop

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The desktop's cursor theme for omanote's window. On Linux the window is GTK under XWayland, which
 * takes its cursors from `XCURSOR_THEME` and `XCURSOR_SIZE`; a desktop that sets its theme only for
 * GTK's Wayland apps (gsettings, as Hyprland and others commonly do) leaves those unset, and omanote
 * then shows the fallback theme (Adwaita) instead of the person's own.
 *
 * Returns the variables to set: none when `XCURSOR_THEME` is already set, or no theme is found.
 * The theme comes from GTK's settings.ini, else gsettings; the size likewise, only if unset.
 */
fun cursorEnvToSet(env: Map<String, String>, settingsIni: String?, gsettings: (key: String) -> String?): Map<String, String> {
    if (!env["XCURSOR_THEME"].isNullOrBlank()) return emptyMap()
    fun ini(key: String) = settingsIni?.lineSequence()?.map { it.trim() }?.firstOrNull { it.startsWith("$key") && it.substringBefore('=').trim() == key }
        ?.substringAfter('=')?.trim()?.trim('"', '\'')?.takeIf { it.isNotEmpty() }
    fun unquote(v: String?) = v?.trim()?.removePrefix("uint32 ")?.trim('\'', '"')?.takeIf { it.isNotEmpty() }
    val theme = ini("gtk-cursor-theme-name") ?: unquote(gsettings("cursor-theme")) ?: return emptyMap()
    val out = linkedMapOf("XCURSOR_THEME" to theme)
    if (env["XCURSOR_SIZE"].isNullOrBlank()) {
        (ini("gtk-cursor-theme-size") ?: unquote(gsettings("cursor-size")))?.takeIf { it.toIntOrNull()?.let { n -> n > 0 } == true }?.let { out["XCURSOR_SIZE"] = it }
    }
    return out
}

/**
 * Sets [cursorEnvToSet]'s variables in this process before GTK starts (it reads them when it opens
 * the display), through libc's setenv: Java can't change its own environment. The slow part (asking
 * gsettings, loading libc through JNA, ~80 ms) runs on its own thread while omanote starts up; the
 * returned call, made just before the first window, waits for it and sets the variables on the
 * calling thread. Linux only; anything that fails leaves the cursor as it was.
 */
fun prepareDesktopCursorTheme(osName: String = System.getProperty("os.name").orEmpty()): () -> Unit {
    if (!osName.startsWith("Linux") || !System.getenv("XCURSOR_THEME").isNullOrBlank()) return {}
    var found: Pair<Map<String, String>, com.sun.jna.Function>? = null
    val work = Thread({
        runCatching {
            val env = System.getenv()
            val config = env["XDG_CONFIG_HOME"]?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.config")
            val ini = File(config, "gtk-3.0/settings.ini").takeIf { it.isFile }?.readText()
            val set = cursorEnvToSet(env, ini, ::gsettingsInterface)
            if (set.isNotEmpty()) found = set to com.sun.jna.NativeLibrary.getInstance("c").getFunction("setenv")
        }
    }, "cursor-theme").apply { isDaemon = true; start() }
    return {
        runCatching {
            work.join(1_500)
            found?.let { (set, setenv) -> for ((k, v) in set) setenv.invokeInt(arrayOf<Any>(k, v, 1)) }
        }
    }
}

/** `gsettings get org.gnome.desktop.interface <key>`, or null (no gsettings, or it took too long). */
private fun gsettingsInterface(key: String): String? = runCatching {
    val p = ProcessBuilder("gsettings", "get", "org.gnome.desktop.interface", key).redirectErrorStream(true).start()
    if (!p.waitFor(1, TimeUnit.SECONDS)) { p.destroy(); return null }
    p.inputStream.bufferedReader().readText().trim().takeIf { p.exitValue() == 0 }
}.getOrNull()
