package com.iambishistha.omanote.desktop.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.EditorState
import com.iambishistha.omanote.editor.model.RichText
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.editor.model.richText
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Selecting in a note being edited, where every line is its own text field. */
@OptIn(ExperimentalTestApi::class)
class NoteSelectionTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var latest: EditorState
    private val copied = mutableListOf<String>()
    private val texts get() = latest.blocks.map { it.richText?.text }

    private fun li(text: String, id: String) = Block.ListItem(id = id, ordered = false, text = RichText(text))

    private fun showNote(dark: Boolean = false) {
        latest = EditorState.open(Schema.NOTE, listOf(li("one line", "a"), li("two line", "b"), li("three line", "c")))
        val clip = object : ClipboardManager {
            override fun getText(): AnnotatedString? = copied.lastOrNull()?.let { AnnotatedString(it) }
            override fun setText(annotatedString: AnnotatedString) { copied += annotatedString.text }
        }
        rule.setContent {
            OmanoteTheme(dark = dark) {
                androidx.compose.runtime.CompositionLocalProvider(LocalClipboardManager provides clip) {
                    var s by remember { mutableStateOf(latest) }
                    // Sized and coloured as a note in an open folder's card.
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.testTag("card").width(560.dp).background(com.iambishistha.omanote.ui.theme.Omanote.colors.surfaceRaised).padding(top = 48.dp, start = 16.dp, end = 16.dp, bottom = 16.dp),
                    ) { BlockEditor(s, { s = it; latest = it }, scrollable = false, contentPadding = 4.dp) }
                    // The app's layer for dialogs on a computer (the link dialog).
                    com.iambishistha.omanote.platform.MenuHost()
                }
            }
        }
    }

    /** The editor as drawn, to desktop/build/screenshots/editor (to look at). */
    private fun shot(name: String) {
        rule.waitForIdle()
        val dir = java.io.File("build/screenshots/editor").apply { mkdirs() }
        javax.imageio.ImageIO.write(rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].captureToImage().toAwtImage(), "png", java.io.File(dir, "$name.png"))
    }

    private fun ctrl(key: Key, field: String = "field-b") = rule.onNodeWithTag(field).performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(key) } }

    /** Shift and the arrows carry a selection past a line's edge, as in any editor. */
    @Test fun shiftDownCarriesTheSelectionIntoTheNextLine() {
        showNote()
        rule.onNodeWithTag("field-a").performMouseInput { click() }
        rule.onNodeWithTag("field-a").performKeyInput { pressKey(Key.MoveHome); withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionDown) } }
        ctrl(Key.C, "field-a")
        assertTrue("got ${copied.lastOrNull()}", copied.lastOrNull()?.startsWith("one line\n") == true)
    }

    @Test fun shiftRightAtALinesEndCrossesIntoTheNext() {
        showNote()
        rule.onNodeWithTag("field-a").performMouseInput { click() }
        rule.onNodeWithTag("field-a").performKeyInput { pressKey(Key.MoveEnd); withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) } }
        ctrl(Key.C, "field-a")
        assertEquals("\nt", copied.lastOrNull())
    }

    @Test fun shiftClickInAnotherLineSelectsToThere() {
        showNote()
        rule.onNodeWithTag("field-a").performMouseInput { click() }
        rule.onNodeWithTag("field-a").performKeyInput { pressKey(Key.MoveHome) }
        rule.onNodeWithTag("field-a").performKeyInput { keyDown(Key.ShiftLeft) }
        rule.onNodeWithTag("field-c").performMouseInput { click(androidx.compose.ui.geometry.Offset(width - 2f, height / 2f)) }
        rule.onNodeWithTag("field-a").performKeyInput { keyUp(Key.ShiftLeft) }
        ctrl(Key.C, "field-a")
        assertEquals("one line\ntwo line\nthree line", copied.lastOrNull())
    }

    @Test fun ctrlASelectsTheWholeNoteNotJustTheLine() {
        showNote()
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        ctrl(Key.A)
        ctrl(Key.C)
        assertEquals("one line\ntwo line\nthree line", copied.last())
        shot("ctrl-a")
        // The toolbar is up for the whole note's selection.
        rule.onNodeWithTag("mark-toolbar").assertExists()
    }

    @Test fun typingOverSelectAllReplacesTheWholeNote() {
        showNote()
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        ctrl(Key.A)
        rule.onNodeWithTag("field-b").performTextInput("x")
        rule.waitForIdle()
        assertEquals(listOf("x"), texts)
    }

    @Test fun backspaceOverSelectAllEmptiesTheNote() {
        showNote()
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        ctrl(Key.A)
        rule.onNodeWithTag("field-b").performKeyInput { pressKey(Key.Backspace) }
        rule.waitForIdle()
        assertEquals(listOf(""), texts)
    }

    @Test fun boldFromTheToolbarCoversEveryLine() {
        showNote()
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        ctrl(Key.A)
        rule.onNodeWithTag("mark-bold").performMouseInput { click() }
        rule.waitForIdle()
        assertEquals(listOf(true, true, true), latest.blocks.map { b -> b.richText!!.marksAt(0, b.richText!!.text.length).contains("bold") })
    }

    private fun select(from: Int, to: Int) {
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        // Past the hidden character each field starts with.
        rule.onNodeWithTag("field-b").performTextInputSelection(androidx.compose.ui.text.TextRange(from + 1, to + 1))
        rule.waitForIdle()
    }
    private fun marks(from: Int, to: Int) = latest.blocks[1].richText!!.marksAt(from, to)

    @Test fun ctrlBMakesTheSelectionBoldAndPlainAgain() {
        showNote()
        select(0, 3)
        ctrl(Key.B)
        assertEquals(setOf("bold"), marks(0, 3))
        ctrl(Key.I)
        assertEquals(setOf("bold", "italic"), marks(0, 3))
        ctrl(Key.B)
        assertEquals(setOf("italic"), marks(0, 3))
        // A note has no underline.
        ctrl(Key.U)
        assertEquals(setOf("italic"), marks(0, 3))
    }

    @Test fun ctrlBWithOnlyACursorIsForWhatsTypedNext() {
        showNote()
        select(8, 8)
        ctrl(Key.B)
        rule.onNodeWithTag("field-b").performTextInput("!")
        rule.waitForIdle()
        assertEquals("two line!", texts[1])
        assertEquals(setOf("bold"), marks(8, 9))
        assertTrue(marks(0, 8).isEmpty())
    }

    @Test fun ctrlBCoversASelectionAcrossLines() {
        showNote()
        select(0, 0)
        ctrl(Key.A)
        ctrl(Key.B)
        assertEquals(listOf(true, true, true), latest.blocks.map { b -> "bold" in b.richText!!.marksAt(0, b.richText!!.text.length) })
    }

    @Test fun anAddressPastedOverWordsBecomesTheirLink() {
        showNote()
        select(0, 3)
        rule.onNodeWithTag("field-b").performTextInput("https://example.com/a")
        rule.waitForIdle()
        assertEquals("two line", texts[1])
        assertEquals("https://example.com/a", (latest.blocks[1].richText!!.spans.single().mark.attrs!!["href"] as kotlinx.serialization.json.JsonPrimitive).content)
        // The cursor is after the words, so typing carries on.
        rule.onNodeWithTag("field-b").performTextInput("!")
        rule.waitForIdle()
        assertEquals("two! line", texts[1])
    }

    @Test fun otherTextPastedOverWordsReplacesThem() {
        showNote()
        select(0, 3)
        rule.onNodeWithTag("field-b").performTextInput("2")
        rule.waitForIdle()
        assertEquals("2 line", texts[1])
    }

    @Test fun anAddressPastedOverAnotherReplacesIt() {
        showNote()
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        rule.onNodeWithTag("field-b").performTextReplacement("${com.iambishistha.omanote.editor.ui.SENTINEL}https://a.example")
        rule.waitForIdle()
        select(0, 17)
        rule.onNodeWithTag("field-b").performTextInput("https://b.example")
        rule.waitForIdle()
        assertEquals("https://b.example", texts[1])
    }

    @Test fun ctrlKAsksForALinkOnlyWithTextSelected() {
        showNote()
        select(3, 3)
        assertEquals(false, com.iambishistha.omanote.platform.KeyShortcuts.link?.invoke() ?: false)
        select(0, 3)
        // The window asks this before it opens search.
        rule.runOnIdle { assertEquals(true, com.iambishistha.omanote.platform.KeyShortcuts.link?.invoke()) }
        rule.onNodeWithTag("link-confirm", useUnmergedTree = true).assertExists()
    }

    @Test fun deleteAtALinesEndJoinsTheNextLineAndKeepsTheCursor() {
        showNote()
        select(8, 8)
        rule.onNodeWithTag("field-b").performKeyInput { pressKey(Key.Delete) }
        rule.waitForIdle()
        assertEquals(listOf("one line", "two linethree line"), texts)
        rule.onNodeWithTag("field-b").performTextInput(" ")
        rule.waitForIdle()
        assertEquals("two line three line", texts[1])
        // Inside a line it's still the field's own.
        rule.onNodeWithTag("field-b").performKeyInput { pressKey(Key.Delete) }
        rule.waitForIdle()
        assertEquals("two line hree line", texts[1])
    }

    @Test fun escapeLeavesTheTextAlone() {
        showNote()
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        ctrl(Key.A)
        rule.onNodeWithTag("field-b").performKeyInput { pressKey(Key.Escape) }
        rule.onNodeWithTag("field-b").performKeyInput { pressKey(Key.Backspace) }
        rule.waitForIdle()
        assertEquals(3, texts.size)
    }

    @Test fun draggingFromOneLineToAnotherSelectsAcrossThem() {
        showNote()
        val a = rule.onNodeWithTag("field-a").fetchSemanticsNode().boundsInRoot
        val c = rule.onNodeWithTag("field-c").fetchSemanticsNode().boundsInRoot
        // From inside "one line" (after "one ") down into "three line" (after "three").
        rule.onNodeWithTag("card").performMouseInput {
            moveTo(androidx.compose.ui.geometry.Offset(a.left + 34f, a.center.y)); press()
            moveTo(androidx.compose.ui.geometry.Offset(a.left + 34f, (a.bottom + c.top) / 2)); moveTo(androidx.compose.ui.geometry.Offset(c.left + 38f, c.center.y)); release()
        }
        shot("drag")
        ctrl(Key.C, "field-a")
        val got = copied.last()
        val lines = got.split("\n")
        // The end of the first line, all of the second, the start of the third.
        assertEquals(got, 3, lines.size)
        assertTrue(got, lines[0].isNotEmpty() && "one line".endsWith(lines[0]) && lines[0] != "one line")
        assertEquals("two line", lines[1])
        assertTrue(got, lines[2].isNotEmpty() && "three line".startsWith(lines[2]) && lines[2] != "three line")
        // The toolbar follows the dragged selection too.
        rule.onNodeWithTag("mark-toolbar").assertExists()
    }

    @Test fun draggingInsideOneLineLeavesItToTheField() {
        showNote()
        val a = rule.onNodeWithTag("field-a").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("card").performMouseInput {
            moveTo(androidx.compose.ui.geometry.Offset(a.left + 2f, a.center.y)); press()
            moveTo(androidx.compose.ui.geometry.Offset(a.left + 30f, a.center.y)); release()
        }
        rule.waitForIdle()
        val sel = rule.onNodeWithTag("field-a").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange]
        assertTrue("$sel", !sel.collapsed)
        // Copy is the field's own: the editor had nothing across lines to copy.
        ctrl(Key.C, "field-a")
        // Copy is the field's own: the editor had nothing across lines to copy.
        assertTrue(copied.none { it.contains("\n") })
    }

    @Test fun theToolbarFloatsOverTheSelectionWithoutMovingTheText() {
        showNote()
        val before = rule.onNodeWithTag("field-c").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        rule.onNodeWithTag("field-b").performTextInputSelection(androidx.compose.ui.text.TextRange(5, 9))
        rule.waitForIdle()
        val bar = rule.onNodeWithTag("mark-toolbar").fetchSemanticsNode().boundsInRoot
        val line = rule.onNodeWithTag("field-b").fetchSemanticsNode().boundsInRoot
        shot("toolbar")
        // Above the line being formatted, and the lines below stay where they were.
        assertTrue("$bar over $line", bar.bottom <= line.top + 1f)
        assertEquals(before, rule.onNodeWithTag("field-c").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun theToolbarWaitsForTheMouseToLetGo() {
        showNote()
        val a = rule.onNodeWithTag("field-a").fetchSemanticsNode().boundsInRoot
        val c = rule.onNodeWithTag("field-c").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("card").performMouseInput {
            moveTo(androidx.compose.ui.geometry.Offset(a.left + 30f, a.center.y)); press()
            moveTo(androidx.compose.ui.geometry.Offset(c.left + 30f, c.center.y))
        }
        rule.waitForIdle()
        rule.onNodeWithTag("mark-toolbar").assertDoesNotExist()
        rule.onNodeWithTag("card").performMouseInput { release() }
        rule.waitForIdle()
        rule.onNodeWithTag("mark-toolbar").assertExists()
    }

    @Test fun aLinkFromTheToolbarLandsOnTheSelectedWords() {
        showNote()
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        rule.onNodeWithTag("field-b").performTextInputSelection(androidx.compose.ui.text.TextRange(1, 4))
        rule.onNodeWithTag("mark-link").performMouseInput { click() }
        rule.waitForIdle()
        // The bar steps aside while the dialog is up.
        rule.onNodeWithTag("mark-toolbar").assertDoesNotExist()
        val url = rule.onNode(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("link-url")), useUnmergedTree = true)
        url.performMouseInput { click() }
        url.performTextReplacement("https://example.com")
        rule.onNodeWithTag("link-confirm", useUnmergedTree = true).performMouseInput { click() }
        rule.waitForIdle()
        val b = latest.blocks[1].richText!!
        assertEquals(listOf("link"), b.spans.map { it.mark.type })
        assertEquals(0 to 3, b.spans.single().let { it.start to it.end })
    }

    @Test fun theToolbarInTheDark() {
        showNote(dark = true)
        rule.onNodeWithTag("field-b").performMouseInput { click() }
        rule.onNodeWithTag("field-b").performTextInputSelection(androidx.compose.ui.text.TextRange(1, 4))
        rule.onNodeWithTag("mark-toolbar").assertExists()
        shot("toolbar-dark")
    }
}
