package com.iambishistha.omanote.desktop

import com.iambishistha.omanote.platform.FilePreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FilePreferencesTest {
    private val dir = Files.createTempDirectory("omanote").toFile()
    private val file = File(dir, "settings.properties")

    @Test fun settingsSurviveAWriteThatFails() {
        FilePreferences(file).edit().putString("theme", "dark").commit()
        // A folder where the new copy goes: the write can't be made, as on a full disk.
        File(dir, "settings.properties.new/x").mkdirs()
        assertFalse(FilePreferences(file).edit().putString("theme", "light").commit())
        assertEquals("dark", FilePreferences(file).getString("theme", null))
    }
}
