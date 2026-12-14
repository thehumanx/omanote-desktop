package com.iambishistha.omanote.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

/** omanote's XWayland window takes the desktop's cursor theme when the session doesn't export it. */
class CursorThemeTest {
    private val none: (String) -> String? = { null }

    @Test fun leavesAnExportedThemeAlone() =
        assertEquals(emptyMap<String, String>(), cursorEnvToSet(mapOf("XCURSOR_THEME" to "Bibata"), "gtk-cursor-theme-name=Other", none))

    @Test fun takesTheThemeFromGsettings() =
        assertEquals(
            mapOf("XCURSOR_THEME" to "Afterglow-cursors"),
            cursorEnvToSet(mapOf("XCURSOR_SIZE" to "24"), null) { if (it == "cursor-theme") "'Afterglow-cursors'" else "uint32 32" },
        )

    @Test fun takesThemeAndSizeFromGtkSettingsFirst() =
        assertEquals(
            mapOf("XCURSOR_THEME" to "Bibata-Modern", "XCURSOR_SIZE" to "28"),
            cursorEnvToSet(emptyMap(), "[Settings]\ngtk-theme-name=Adwaita\ngtk-cursor-theme-name=Bibata-Modern\ngtk-cursor-theme-size=28\n") { "'ignored'" },
        )

    @Test fun takesTheSizeFromGsettingsWhenUnset() =
        assertEquals(
            mapOf("XCURSOR_THEME" to "Afterglow-cursors", "XCURSOR_SIZE" to "24"),
            cursorEnvToSet(emptyMap(), null) { if (it == "cursor-theme") "'Afterglow-cursors'" else "uint32 24" },
        )

    @Test fun nothingWhenNoThemeIsFound() = assertEquals(emptyMap<String, String>(), cursorEnvToSet(emptyMap(), null, none))
}
