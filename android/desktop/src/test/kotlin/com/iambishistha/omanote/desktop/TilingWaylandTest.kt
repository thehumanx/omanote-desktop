package com.iambishistha.omanote.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TilingWaylandTest {
    @Test fun hyprlandAndSwayNeedIt() {
        assertTrue(needsNonReparenting("Linux", mapOf("XDG_CURRENT_DESKTOP" to "Hyprland")))
        assertTrue(needsNonReparenting("Linux", mapOf("HYPRLAND_INSTANCE_SIGNATURE" to "abc")))
        assertTrue(needsNonReparenting("Linux", mapOf("SWAYSOCK" to "/run/user/1000/sway.sock")))
        assertTrue(needsNonReparenting("Linux", mapOf("XDG_CURRENT_DESKTOP" to "sway:wlroots")))
        assertTrue(needsNonReparenting("Linux", mapOf("XDG_CURRENT_DESKTOP" to "niri")))
    }

    @Test fun reparentingDesktopsAndOtherSystemsDont() {
        assertFalse(needsNonReparenting("Linux", mapOf("XDG_CURRENT_DESKTOP" to "GNOME")))
        assertFalse(needsNonReparenting("Linux", mapOf("XDG_CURRENT_DESKTOP" to "KDE")))
        assertFalse(needsNonReparenting("Linux", emptyMap()))
        assertFalse(needsNonReparenting("Mac OS X", mapOf("XDG_CURRENT_DESKTOP" to "Hyprland")))
    }

    @Test fun leavesItToJavaWhenTheVariableIsAlreadySet() {
        assertFalse(needsNonReparenting("Linux", mapOf("XDG_CURRENT_DESKTOP" to "Hyprland", "_JAVA_AWT_WM_NONREPARENTING" to "1")))
    }
}
