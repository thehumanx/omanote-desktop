package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.ui.bookmarks.BookmarkCard
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** A click with the mouse on a bookmark reaches the app's link handler. */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class LinkClickTest {
    @get:Rule val rule = createComposeRule()

    @Test fun clickingABookmarkOpensItsLink() {
        val opened = mutableListOf<String>()
        val handler = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        rule.setContent {
            OmanoteTheme(dark = false) {
                CompositionLocalProvider(LocalUriHandler provides handler) {
                    BookmarkCard(Bookmark(id = "b1", url = "https://example.com/a", title = "Example post"), null, onEdit = {}, onDelete = {})
                }
            }
        }
        rule.onNodeWithText("Example post").performMouseInput { click() }
        rule.waitForIdle()
        assertEquals(listOf("https://example.com/a"), opened)
    }

    private val long = "https://notifications.example.com/g/vib/" + "AGSJxQxkIK8MWIYOHUEeo5cZqfV4Wty9".repeat(5)

    /** A note with a long address alone, one with words round it, and a short one, 400 wide. */
    private fun showNote(opened: MutableList<String> = mutableListOf()) {
        val handler = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        rule.setContent {
            OmanoteTheme(dark = false) {
                CompositionLocalProvider(LocalUriHandler provides handler) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("page").requiredSize(400.dp, 420.dp).background(com.iambishistha.omanote.ui.theme.Omanote.colors.surfaceRaised)) {
                        com.iambishistha.omanote.ui.components.RichTextPreview("one\n$long\nread $long today\nsee https://a.example/b now", style = com.iambishistha.omanote.editor.ui.noteBodyStyle())
                    }
                }
            }
        }
    }

    private fun shot(name: String) = javax.imageio.ImageIO.write(rule.onNodeWithTag("page").captureToImage().toAwtImage(), "png", java.io.File("build/screenshots/$name.png").apply { parentFile.mkdirs() })

    @Test fun aLongAddressTakesOneLineAndOpensWhole() {
        val opened = mutableListOf<String>()
        showNote(opened)
        shot("long-link")
        val one = rule.onNodeWithText("one").fetchSemanticsNode().size.height
        assertEquals("one line", one, rule.onNodeWithText(long).fetchSemanticsNode().size.height)
        rule.onAllNodesWithContentDescription(long)[0].performMouseInput { click() }
        rule.waitForIdle()
        assertEquals(listOf(long), opened)
    }

    @Test fun restingOnACutAddressShowsItWhole() {
        showNote()
        val tips = { rule.onAllNodesWithText(long, substring = false).fetchSemanticsNodes().size }
        val before = tips()
        rule.onAllNodesWithContentDescription(long)[0].performMouseInput { moveTo(center) }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
        assertEquals(before + 1, tips())
        javax.imageio.ImageIO.write(rule.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureToImage().toAwtImage(), "png", java.io.File("build/screenshots/long-link-tip.png"))
        rule.onAllNodesWithContentDescription(long)[0].performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(5f, 400f)) }
        rule.waitForIdle()
        // One shown whole already has no tip.
        rule.onNodeWithContentDescription("https://a.example/b").performMouseInput { moveTo(center) }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("https://a.example/b").fetchSemanticsNodes().size)
    }

    @Test fun copyingTheTextGivesTheWholeAddress() {
        var copied: String? = null
        val clip = object : androidx.compose.ui.platform.Clipboard {
            override val nativeClipboard get() = error("not used")
            override suspend fun getClipEntry(): androidx.compose.ui.platform.ClipEntry? = null
            override suspend fun setClipEntry(clipEntry: androidx.compose.ui.platform.ClipEntry?) {
                copied = (clipEntry?.nativeClipEntry as? java.awt.datatransfer.Transferable)?.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String
            }
        }
        rule.setContent {
            OmanoteTheme(dark = false) {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalClipboard provides clip) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("page").requiredSize(400.dp, 420.dp)) {
                        androidx.compose.foundation.text.selection.SelectionContainer { com.iambishistha.omanote.ui.components.RichTextPreview("one\n$long\nthree", style = com.iambishistha.omanote.editor.ui.noteBodyStyle()) }
                    }
                }
            }
        }
        rule.onNodeWithTag("page").performMouseInput {
            moveTo(androidx.compose.ui.geometry.Offset(1f, 12f)); press(); moveTo(androidx.compose.ui.geometry.Offset(20f, 30f)); moveTo(androidx.compose.ui.geometry.Offset(390f, 66f)); release()
        }
        rule.onNodeWithTag("page").performKeyInput { withKeyDown(androidx.compose.ui.input.key.Key.CtrlLeft) { pressKey(androidx.compose.ui.input.key.Key.C) } }
        rule.waitUntil(3_000) { copied != null }
        assertEquals("one$long" + "three", copied!!.replace("\n", ""))
    }

    @Test fun clickingALinkInANoteOpensIt() {
        val opened = mutableListOf<String>()
        val handler = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        rule.setContent {
            OmanoteTheme(dark = false) {
                CompositionLocalProvider(LocalUriHandler provides handler) {
                    com.iambishistha.omanote.ui.canvas.CanvasNoteBlock(com.iambishistha.omanote.domain.Note(id = "n1", body = "https://example.com/b"), edits = com.iambishistha.omanote.ui.notes.NoteEdits(null, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)), onDelete = {})
                }
            }
        }
        rule.onNodeWithText("example.com", substring = true).performMouseInput { click(androidx.compose.ui.geometry.Offset(left + 20f, centerY)) }
        rule.waitForIdle()
        assertEquals(listOf("https://example.com/b"), opened)
    }
}
