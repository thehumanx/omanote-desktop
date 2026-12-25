package com.iambishistha.omanote.desktop.link

import com.sun.jna.Callback
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer

/**
 * Who has the keyboard inside omanote's window on Linux. The link panel's web view is a GTK
 * widget in the same window as omanote, and once it has GTK's keyboard focus (a click or the
 * pointer on the page) it keeps it: a click back on omanote's side only moves Compose's focus, so
 * a field there shows its cursor blinking while every key still goes to the page. [takeBack]
 * moves GTK's focus off the web view, so keys reach omanote again.
 *
 * GTK is called only on its own thread (the window's event loop); from anywhere else the call is
 * queued there.
 */
/** dlopen's RTLD_LAZY, without RTLD_GLOBAL. */
internal const val RTLD_LAZY = 1

internal object GtkKeyboard {
    // OMANOTE_KEEP_PAGE_KEYBOARD=1: the old behaviour, to compare on the same build.
    private val linux = System.getProperty("os.name").orEmpty().lowercase().contains("linux") && System.getenv("OMANOTE_KEEP_PAGE_KEYBOARD") != "1"
    private val gtk by lazy { local("gtk-3") }
    private val glib by lazy { local("glib-2.0") }
    private val gobject by lazy { local("gobject-2.0") }
    private val gdk by lazy { local("gdk-3") }
    private val x11 by lazy { local("X11") }

    /**
     * Opened for these calls alone. JNA opens a library globally by default, which put GTK's own
     * dependencies, the system's SQLite among them, where every library looks up its functions:
     * omanote's bundled SQLite then called the system's copy the first time it needed a function
     * (saving a page's search entry after a click beside a link) and the app crashed.
     */
    private fun local(name: String): NativeLibrary? =
        runCatching { NativeLibrary.getInstance(name, mapOf(com.sun.jna.Library.OPTION_OPEN_FLAGS to RTLD_LAZY)) }.getOrNull()

    // OMANOTE_KEYBOARD_LOG=1: each take-back's view of GTK's windows and X's focus, on stderr.
    private val log = System.getenv("OMANOTE_KEYBOARD_LOG") == "1"

    /** Held so the queued call isn't collected before GTK runs it. */
    private val queued = object : Callback {
        @Suppress("unused")
        fun callback(@Suppress("UNUSED_PARAMETER") data: Pointer?): Int { moveOffWebView(); return 0 } // G_SOURCE_REMOVE
    }

    /** True when the page has the keyboard (for tests and the debug keys); false off Linux. */
    fun webViewHasKeyboard(): Boolean = linux && onGtkThread() && focusedWebViews().isNotEmpty()

    /** Moves the keyboard from the page to omanote's side, if the page has it. */
    fun takeBack() {
        if (log) System.err.println("KBD press linux=$linux gtk=${gtk != null} gtkThread=${runCatching { onGtkThread() }.getOrNull()}")
        if (!linux || gtk == null) return
        if (onGtkThread()) moveOffWebView() else glib?.getFunction("g_idle_add")?.invokeInt(arrayOf(queued, null))
    }

    private fun onGtkThread(): Boolean {
        val g = glib ?: return false
        val context = g.getFunction("g_main_context_default").invokePointer(emptyArray())
        return g.getFunction("g_main_context_is_owner").invokeInt(arrayOf(context)) != 0
    }

    private fun moveOffWebView(): Boolean {
        val g = gtk ?: return false
        if (log) describe("before")
        val pages = focusedWebViews()
        if (pages.isEmpty()) return false
        // The page lives in a window of its own, laid over omanote's: GTK's focus leaves the web
        // view there, and the X keyboard focus goes back to omanote's own window.
        for (window in pages) g.getFunction("gtk_window_set_focus").invokeVoid(arrayOf(window, null))
        val main = toplevels().firstOrNull { it !in pages && typeName(it)?.endsWith("ApplicationWindow") == true } ?: return true
        val d = gdk ?: return true
        val x = x11 ?: return true
        val gdkWindow = g.getFunction("gtk_widget_get_window").invokePointer(arrayOf(main)) ?: return true
        val xid = d.getFunction("gdk_x11_window_get_xid").invokeLong(arrayOf(gdkWindow))
        val display = d.getFunction("gdk_display_get_default").invokePointer(emptyArray()) ?: return true
        val xDisplay = d.getFunction("gdk_x11_display_get_xdisplay").invokePointer(arrayOf(display)) ?: return true
        // RevertToParent (2), CurrentTime (0).
        x.getFunction("XSetInputFocus").invokeInt(arrayOf(xDisplay, com.sun.jna.NativeLong(xid), 2, com.sun.jna.NativeLong(0)))
        d.getFunction("gdk_display_flush").invokeVoid(arrayOf(display))
        if (log) { System.err.println("KBD XSetInputFocus main xid=0x${xid.toString(16)}"); describe("after") }
        return true
    }

    private fun xidOf(window: Pointer): Long {
        val gdkWindow = gtk?.getFunction("gtk_widget_get_window")?.invokePointer(arrayOf(window)) ?: return 0
        return gdk?.getFunction("gdk_x11_window_get_xid")?.invokeLong(arrayOf(gdkWindow)) ?: 0
    }

    /** Debug: every toplevel's X id, focus and GTK focus widget, and X's own focus window. */
    private fun describe(tag: String) {
        val g = gtk ?: return
        for (w in toplevels()) {
            val focus = g.getFunction("gtk_window_get_focus").invokePointer(arrayOf(w))
            System.err.println("KBD $tag ${typeName(w)} xid=0x${xidOf(w).toString(16)} mapped=${g.getFunction("gtk_widget_get_mapped").invokeInt(arrayOf(w))} active=${g.getFunction("gtk_window_is_active").invokeInt(arrayOf(w))} toplevelFocus=${g.getFunction("gtk_window_has_toplevel_focus").invokeInt(arrayOf(w))} focus=${focus?.let { typeName(it) }}")
        }
        val d = gdk ?: return
        val x = x11 ?: return
        val display = d.getFunction("gdk_display_get_default").invokePointer(emptyArray()) ?: return
        val xDisplay = d.getFunction("gdk_x11_display_get_xdisplay").invokePointer(arrayOf(display)) ?: return
        x.getFunction("XSync").invokeInt(arrayOf(xDisplay, 0))
        val out = com.sun.jna.ptr.NativeLongByReference()
        val revert = com.sun.jna.ptr.IntByReference()
        x.getFunction("XGetInputFocus").invokeInt(arrayOf(xDisplay, out, revert))
        System.err.println("KBD $tag X focus=0x${out.value.toLong().toString(16)}")
    }

    private fun typeName(instance: Pointer): String? = gobject?.getFunction("g_type_name_from_instance")?.invokeString(arrayOf(instance), false)

    /** omanote's toplevel windows whose keyboard focus is in a web view. */
    private fun focusedWebViews(): List<Pointer> {
        val g = gtk ?: return emptyList()
        return toplevels().filter { window ->
            val focus = g.getFunction("gtk_window_get_focus").invokePointer(arrayOf(window))
            focus != null && typeName(focus)?.startsWith("WebKit") == true
        }
    }

    /** GTK's toplevel windows in this process. */
    private fun toplevels(): List<Pointer> {
        val g = gtk ?: return emptyList()
        val list = g.getFunction("gtk_window_list_toplevels").invokePointer(emptyArray()) ?: return emptyList()
        val out = mutableListOf<Pointer>()
        var node: Pointer? = list
        while (node != null) {
            // GList: data, next, prev.
            node.getPointer(0)?.let { out += it }
            node = node.getPointer(Native.POINTER_SIZE.toLong())
        }
        glib?.getFunction("g_list_free")?.invokeVoid(arrayOf(list))
        return out
    }
}
