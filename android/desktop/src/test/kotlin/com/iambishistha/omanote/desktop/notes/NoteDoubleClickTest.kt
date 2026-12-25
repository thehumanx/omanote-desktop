package com.iambishistha.omanote.desktop.notes

import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.AnnotatedString
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.ui.notes.NoteCard
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp

/** On a computer a note edits on a double-click, so a click or a drag across it can select its words. */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class NoteDoubleClickTest {
    @get:Rule val rule = createComposeRule()
    private var edits = 0
    private var deletes = 0
    private val copied = mutableListOf<String>()

    private fun show() {
        val note = Note(id = "n1", body = "Pack the bags before the train leaves", createdAt = 0L, updatedAt = 0L, createdDateKey = "2026-12-22")
        val clip = object : ClipboardManager {
            override fun getText(): AnnotatedString? = null
            override fun setText(annotatedString: AnnotatedString) { copied += annotatedString.text }
        }
        rule.setContent {
            OmanoteTheme {
                // A selection copies through the newer clipboard (LocalClipboard); a fake one, so the test never touches the real one.
                val fake = object : androidx.compose.ui.platform.Clipboard {
                    override suspend fun getClipEntry(): androidx.compose.ui.platform.ClipEntry? = null
                    override suspend fun setClipEntry(clipEntry: androidx.compose.ui.platform.ClipEntry?) {
                        val t = clipEntry?.nativeClipEntry as? java.awt.datatransfer.Transferable ?: return
                        copied += t.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor) as String
                    }
                    override val nativeClipboard: androidx.compose.ui.platform.NativeClipboard get() = error("not in this test")
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalClipboardManager provides clip, androidx.compose.ui.platform.LocalClipboard provides fake) {
                    NoteCard(note, onEdit = { edits++ }, onDelete = { deletes++ }, modifier = androidx.compose.ui.Modifier.width(480.dp))
                }
            }
        }
    }

    @Test fun aClickDoesNotEditButADoubleClickDoes() {
        show()
        rule.onNodeWithTag("note-row").performMouseInput { click() }
        rule.waitForIdle()
        assertEquals("one click", 0, edits)
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag("note-row").performMouseInput { doubleClick() }
        rule.waitForIdle()
        assertEquals("a double-click", 1, edits)
    }

    @Test fun aDragSelectsTheWordsInsteadOfDeleting() {
        show()
        rule.onNodeWithTag("note-row").performMouseInput {
            moveTo(androidx.compose.ui.geometry.Offset(width - 4f, height / 2f))
            press()
            repeat(12) { i -> moveTo(androidx.compose.ui.geometry.Offset(width - 4f - (width - 12f) * (i + 1) / 12f, height / 2f)) }
            release()
        }
        rule.waitForIdle()
        assertEquals("no swipe-delete", 0, deletes)
        assertEquals("no edit", 0, edits)
        rule.onNodeWithTag("note-row").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.C) } }
        rule.waitForIdle()
        val got = copied.lastOrNull()
        assertTrue("copied: $got", got?.contains("train") == true)
    }
}

