package com.iambishistha.omanote.desktop.update

import org.junit.Assert.assertEquals
import org.junit.Test

class PlatformKeyTest {
    @Test fun namesEachInstall() {
        assertEquals("windows-x64", platformKey("Windows 11", "amd64", null))
        assertEquals("macos-arm64", platformKey("Mac OS X", "aarch64", null))
        assertEquals("macos-x64", platformKey("Mac OS X", "x86_64", null))
        assertEquals("linux-appimage", platformKey("Linux", "amd64", "/home/sam/Apps/omanote.AppImage"))
        assertEquals("linux-deb", platformKey("Linux", "amd64", null))
    }
}
