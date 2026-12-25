package com.iambishistha.omanote.desktop.link

import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A video that can't play on Linux says what's missing and how to get it. */
class VideoHelpTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theCommandFitsTheDistribution() {
        assertTrue(videoHelp("Linux", "NAME=\"Arch Linux\"\nID=arch").command!!.startsWith("sudo pacman"))
        assertTrue(videoHelp("Linux", "ID=manjaro\nID_LIKE=arch").command!!.startsWith("sudo pacman"))
        assertTrue(videoHelp("Linux", "ID=ubuntu\nID_LIKE=debian").command!!.startsWith("sudo apt"))
        assertTrue(videoHelp("Linux", "ID=linuxmint\nID_LIKE=\"ubuntu debian\"").command!!.startsWith("sudo apt"))
    }

    @Test fun anotherSystemGetsNoCommandThatWouldNotWork() {
        videoHelp("Linux", "ID=nixos").let { assertNull(it.command); assertTrue("GStreamer" in it.message) }
        videoHelp("Linux", "").let { assertNull(it.command); assertTrue("GStreamer" in it.message) }
        for (os in listOf("Mac OS X", "Windows 11")) videoHelp(os, "").let { assertNull(it.command); assertTrue("GStreamer" !in it.message) }
    }

    @Test fun theCommandIsCopied() {
        var kept: AnnotatedString? = null
        val clipboard = object : ClipboardManager { override fun setText(annotatedString: AnnotatedString) { kept = annotatedString }; override fun getText() = kept }
        val help = videoHelp("Linux", "ID=arch")
        rule.setContent { CompositionLocalProvider(LocalClipboardManager provides clipboard) { OmanoteTheme { VideoNotice(help) {} } } }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Copy install command").performClick()
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("Copied").assertExists()
        assertEquals(help.command, kept?.text)
    }
}
