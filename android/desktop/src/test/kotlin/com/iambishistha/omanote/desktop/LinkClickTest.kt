package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.ui.bookmarks.BookmarkCard
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** A click with the mouse on a bookmark reaches the app's link handler. */
@OptIn(ExperimentalTestApi::class)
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
