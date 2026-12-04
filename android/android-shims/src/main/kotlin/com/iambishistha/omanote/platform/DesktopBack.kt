package com.iambishistha.omanote.platform

import androidx.compose.runtime.staticCompositionLocalOf

class DesktopBackHandler(var enabled: Boolean, var onBack: () -> Unit)

/** The window's back handlers, latest first: Escape goes to the latest enabled one. */
class DesktopBackDispatcher {
    private val handlers = ArrayList<DesktopBackHandler>()

    @Synchronized fun add(h: DesktopBackHandler) { handlers += h }
    @Synchronized fun remove(h: DesktopBackHandler) { handlers -= h }

    /** Returns true when a handler took it. */
    fun back(): Boolean {
        val h = synchronized(this) { handlers.lastOrNull { it.enabled } } ?: return false
        h.onBack()
        return true
    }
}

val LocalDesktopBack = staticCompositionLocalOf { DesktopBackDispatcher() }
