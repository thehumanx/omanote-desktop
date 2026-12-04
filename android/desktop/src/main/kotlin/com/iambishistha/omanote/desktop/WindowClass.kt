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

/** The class omanote's windows carry, as its .desktop file's StartupWMClass says. */
const val WINDOW_CLASS = "omanote"
