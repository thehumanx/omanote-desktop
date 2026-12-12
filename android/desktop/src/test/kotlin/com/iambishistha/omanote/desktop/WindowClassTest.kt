package com.iambishistha.omanote.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The window's class is what docks match to omanote.desktop (and its icon). */
class WindowClassTest {
    /** Stands in for X11's toolkit, which keeps the class in a static field of this name. */
    open class FakeX11Toolkit { companion object { @JvmStatic var awtAppClassName: String? = "java-lang-Thread" } }
    class SubToolkit : FakeX11Toolkit()

    @Test fun namesNucleusWindowsForWaylandAndX11() {
        val props = java.util.Properties()
        nameNucleusWindows("omanote", props)
        assertEquals("omanote", props.getProperty("nucleus.app.id"))
        assertEquals("omanote", props.getProperty("nucleus.app.linux.desktop.entry.id"))
        assertEquals("omanote", props.getProperty("nucleus.app.linux.startup.wm.class"))
    }

    @Test fun setsTheToolkitsClassName() {
        assertTrue(nameWindowClass(WINDOW_CLASS, SubToolkit()))
        assertEquals("omanote", FakeX11Toolkit.awtAppClassName)
    }

    @Test fun aToolkitWithoutOneIsLeftAlone() {
        assertFalse(nameWindowClass(WINDOW_CLASS, Any()))
    }

    @Test fun theDesktopFileNamesTheSameClass() {
        val entry = java.io.File("packaging/omanote.desktop").readText()
        assertTrue(entry.lines().contains("StartupWMClass=$WINDOW_CLASS"))
    }
}
