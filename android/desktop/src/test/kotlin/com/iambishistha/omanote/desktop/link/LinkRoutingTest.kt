package com.iambishistha.omanote.desktop.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LinkRoutingTest {
    private val emptyTempDir: File = Files.createTempDirectory("libs").toFile()
    private fun dirContaining(name: String): File = Files.createTempDirectory("libs").toFile().also { File(it, name).writeText("") }

    @Test fun webLinksOpenInThePanel() {
        assertEquals(LinkTarget.PANEL, linkTarget("https://example.com/a", openInApp = true, webViewAvailable = true))
        assertEquals(LinkTarget.PANEL, linkTarget("HTTP://example.com", openInApp = true, webViewAvailable = true))
    }

    @Test fun otherSchemesGoToTheSystem() =
        listOf("mailto:a@b.c", "tel:123", "file:///tmp/x", "omanote://x", "not a uri at all %%").forEach { assertEquals(it, LinkTarget.SYSTEM, linkTarget(it, true, true)) }

    @Test fun theSettingOffSendsEverythingToTheBrowser() =
        assertEquals(LinkTarget.SYSTEM, linkTarget("https://example.com", openInApp = false, webViewAvailable = true))

    @Test fun linuxWithoutWebKitOpensInTheBrowser() {
        assertFalse(webViewAvailable("Linux", libDirs = listOf(emptyTempDir), ldconfig = { "libgtk-3.so.0 => /usr/lib/libgtk-3.so.0" }))
        assertEquals(LinkTarget.SYSTEM, linkTarget("https://example.com", true, webViewAvailable = false))
    }

    @Test fun linuxFindsWebKitInALibDirOrLdconfig() {
        assertTrue(webViewAvailable("Linux", listOf(dirContaining("libwebkit2gtk-4.1.so.0")), ldconfig = { null }))
        assertTrue(webViewAvailable("Linux", listOf(emptyTempDir), ldconfig = { "\tlibwebkit2gtk-4.1.so.0 (libc6,x86-64) => /usr/lib/libwebkit2gtk-4.1.so.0" }))
    }

    @Test fun macAndWindowsHaveTheirWebViews() =
        listOf("Mac OS X", "Windows 11").forEach { assertTrue(webViewAvailable(it, emptyList()) { null }) }
}
