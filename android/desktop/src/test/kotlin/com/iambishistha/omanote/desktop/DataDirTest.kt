package com.iambishistha.omanote.desktop

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DataDirTest {
    @Test fun windowsUsesAppData() {
        assertEquals(File("C:\\Users\\sam\\AppData\\Roaming", "omanote"), dataDir("Windows 11", mapOf("APPDATA" to "C:\\Users\\sam\\AppData\\Roaming"), "C:\\Users\\sam"))
    }

    @Test fun windowsWithoutAppDataFallsBackToTheRoamingFolder() {
        assertEquals(File("C:\\Users\\sam/AppData/Roaming", "omanote"), dataDir("Windows 10", emptyMap(), "C:\\Users\\sam"))
    }

    @Test fun macUsesApplicationSupport() {
        assertEquals(File("/Users/sam/Library/Application Support", "omanote"), dataDir("Mac OS X", emptyMap(), "/Users/sam"))
    }

    @Test fun linuxIsUnchanged() {
        assertEquals(File("/home/sam/.local/share", "omanote"), dataDir("Linux", emptyMap(), "/home/sam"))
        assertEquals(File("/data/xdg", "omanote"), dataDir("Linux", mapOf("XDG_DATA_HOME" to "/data/xdg"), "/home/sam"))
    }
}
