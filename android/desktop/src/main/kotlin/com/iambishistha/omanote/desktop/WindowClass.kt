package com.iambishistha.omanote.desktop

/**
 * Names the app's windows [name] on Linux (X11 and XWayland's WM_CLASS). Docks, switchers and
 * launchers match a window to its .desktop entry, and so its icon, by this class. Left alone,
 * Java names it after the thread that opened the window (`java-lang-Thread`), which matches no
 * app, so a generic icon shows. Must run before the first window; needs
 * `--add-opens java.desktop/sun.awt.X11=ALL-UNNAMED`. Returns whether it took (false off X11).
 */
fun nameWindowClass(name: String, toolkit: Any = java.awt.Toolkit.getDefaultToolkit()): Boolean = runCatching {
    val field = generateSequence<Class<*>>(toolkit.javaClass) { it.superclass }
        .firstNotNullOfOrNull { c -> c.declaredFields.firstOrNull { it.name == "awtAppClassName" } }
        ?: return false
    field.isAccessible = true
    field.set(toolkit, name)
    true
}.getOrDefault(false)

/**
 * Names omanote's Nucleus window [name] on Linux: its Wayland app id and its X11 WM_CLASS, which
 * docks and switchers match to the .desktop entry (and its icon). Left alone, it's `Java`.
 * Must run before the first window.
 */
fun nameNucleusWindows(name: String, props: java.util.Properties = System.getProperties()) {
    props.setProperty("nucleus.app.id", name)
    props.setProperty("nucleus.app.linux.desktop.entry.id", name)
    props.setProperty("nucleus.app.linux.startup.wm.class", name)
}

/** The class omanote's windows carry, as its .desktop file's StartupWMClass says. */
const val WINDOW_CLASS = "omanote"

/**
 * Whether Java must be told the window manager doesn't reparent: under a tiling Wayland compositor
 * (Hyprland, sway, river, niri) Java otherwise draws only the window's first size and the rest of the
 * tiled window stays black. Not when the person already set `_JAVA_AWT_WM_NONREPARENTING`.
 */
fun needsNonReparenting(osName: String, env: Map<String, String>): Boolean {
    if (!osName.startsWith("Linux") || env.containsKey("_JAVA_AWT_WM_NONREPARENTING")) return false
    if (env.containsKey("HYPRLAND_INSTANCE_SIGNATURE") || env.containsKey("SWAYSOCK") || env.containsKey("NIRI_SOCKET")) return true
    val desktops = env["XDG_CURRENT_DESKTOP"].orEmpty().lowercase().split(':')
    return desktops.any { it in TILING_COMPOSITORS }
}

private val TILING_COMPOSITORS = setOf("hyprland", "sway", "river", "niri", "wlroots", "qtile", "dwl")

/**
 * What `_JAVA_AWT_WM_NONREPARENTING=1` does, for the packaged app, whose launchers can't set it:
 * the JDK caches that variable in `XWM.awtWMNonReparenting` (-1 until read). Must run before the
 * first window; needs `--add-opens java.desktop/sun.awt.X11=ALL-UNNAMED`. Returns whether it took.
 */
fun markNonReparenting(): Boolean = runCatching {
    val field = Class.forName("sun.awt.X11.XWM").getDeclaredField("awtWMNonReparenting")
    field.isAccessible = true
    field.setInt(null, 1)
    true
}.getOrDefault(false)
