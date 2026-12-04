package com.iambishistha.omanote.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

/** Sharp text under Hyprland's fractional scaling (the owner's 1.0667 laptop screen). */
class DisplayScaleTest {
    private val monitors = """[{"id": 0, "name": "eDP-1", "scale": 1.07, "focused": true}]"""

    private fun scale(env: Map<String, String>, zero: Boolean) = extraUiScale(env::get) { cmd ->
        if ("getoption" in cmd) """{"option": "xwayland:force_zero_scaling", "int": ${if (zero) 1 else 0}, "set": true}""" else monitors
    }

    @Test fun notHyprlandIsLeftAlone() = assertEquals(1f, scale(emptyMap(), zero = true))
    @Test fun hyprlandStretchingItIsLeftAlone() = assertEquals(1f, scale(mapOf("HYPRLAND_INSTANCE_SIGNATURE" to "x"), zero = false))
    @Test fun zeroScalingTakesTheMonitorsScale() = assertEquals(1.07f, scale(mapOf("HYPRLAND_INSTANCE_SIGNATURE" to "x"), zero = true))
    @Test fun overrideWins() = assertEquals(1.25f, scale(mapOf("OMANOTE_SCALE" to "1.25", "HYPRLAND_INSTANCE_SIGNATURE" to "x"), zero = false))
}
