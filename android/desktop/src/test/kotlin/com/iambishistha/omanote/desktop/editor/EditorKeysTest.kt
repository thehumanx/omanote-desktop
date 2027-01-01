package com.iambishistha.omanote.desktop.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.EditorState
import com.iambishistha.omanote.editor.model.RichText
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.editor.model.Span
import com.iambishistha.omanote.editor.model.richText
import com.iambishistha.omanote.editor.pm.PmMark
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The keyboard and the mouse in the editor, where every line is its own text field: undo, arrows, code, paste and links. */
@OptIn(ExperimentalTestApi::class)
class EditorKeysTest {
    @get:Rule val rule = createComposeRule()
    private var state by mutableStateOf(EditorState.open(Schema.NOTE, emptyList()))
    private val copied = mutableListOf<String>()
    private val opened = mutableListOf<String>()
    private val texts get() = state.blocks.map { it.richText?.text ?: (it as? Block.CodeBlock)?.code }

    private fun p(text: String, id: String) = Block.Paragraph(id = id, text = RichText(text))
    private fun li(text: String, id: String) = Block.ListItem(id = id, ordered = false, text = RichText(text))
    private fun linked() = Block.Paragraph(id = "a", text = RichText("go here", listOf(Span(0, 7, PmMark("link", JsonObject(mapOf("href" to JsonPrimitive("https://a.example"))))))))

    private fun show(schema: Schema, vararg blocks: Block) {
        state = EditorState.open(schema, blocks.toList())
        val clip = object : ClipboardManager {
            override fun getText(): AnnotatedString? = copied.lastOrNull()?.let { AnnotatedString(it) }
            override fun setText(annotatedString: AnnotatedString) { copied += annotatedString.text }
        }
        val uri = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        rule.setContent {
            OmanoteTheme(dark = false) {
                @Suppress("DEPRECATION")
                CompositionLocalProvider(LocalClipboardManager provides clip, LocalUriHandler provides uri) {
                    Box(Modifier.testTag("card").width(560.dp).background(com.iambishistha.omanote.ui.theme.Omanote.colors.surfaceRaised).padding(top = 48.dp, start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                        BlockEditor(state, { state = it }, scrollable = false, contentPadding = 4.dp)
                    }
                    com.iambishistha.omanote.platform.MenuHost()
                }
            }
        }
    }
    private fun field(id: String) = rule.onNodeWithTag("field-$id")
    private fun click(id: String) { field(id).performMouseInput { click() }; rule.waitForIdle() }
    private fun press(id: String, keys: List<Key>) = keys.forEach { k -> field(id).performKeyInput { pressKey(k) }; rule.waitForIdle() }
    private fun press(id: String, key: Key) = press(id, listOf(key))
    private fun ctrl(id: String, key: Key, shift: Boolean = false) {
        field(id).performKeyInput { withKeyDown(Key.CtrlLeft) { if (shift) withKeyDown(Key.ShiftLeft) { pressKey(key) } else pressKey(key) } }
        rule.waitForIdle()
    }
    /** Where the cursor is: the line that has the keyboard, and the place in its words. */
    private fun cursor(): Pair<String, Int> {
        val id = state.blocks.map { it.id }.first { id -> runCatching { field(id).assertIsFocused() }.isSuccess }
        return id to field(id).fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange)!!.let { s: TextRange -> s.end - 1 }
    }

    @Test fun undoAndRedoCoverTheWholeNote() {
        show(Schema.NOTE, p("one", "a"), p("two", "b"), p("three", "c"))
        click("b")
        ctrl("b", Key.A)
        press("b", Key.Backspace)
        assertEquals(listOf(""), texts)
        val id = state.blocks.single().id
        ctrl(id, Key.Z)
        assertEquals(listOf("one", "two", "three"), texts)
        ctrl(cursor().first, Key.Z, shift = true)
        assertEquals(listOf(""), texts)
    }

    @Test fun undoTakesBackBoldAndEnter() {
        show(Schema.NOTE, p("one two", "a"))
        click("a")
        ctrl("a", Key.A)
        ctrl("a", Key.B)
        assertEquals(1, state.blocks[0].richText!!.spans.size)
        ctrl("a", Key.Z)
        assertEquals(0, state.blocks[0].richText!!.spans.size)
        press("a", listOf(Key.MoveEnd, Key.Enter))
        assertEquals(2, texts.size)
        ctrl("a", Key.Z)
        assertEquals(listOf("one two"), texts)
    }

    /** An edit that came in from another device must not be undone into the page as it was before it. */
    @Test fun undoStopsAtANewDocument() {
        show(Schema.PAGE, p("one", "a"))
        click("a")
        field("a").performTextInput("X")
        rule.runOnIdle { state = EditorState.open(Schema.PAGE, listOf(p("from the phone", "z"))) }
        click("z")
        ctrl("z", Key.Z)
        assertEquals(listOf("from the phone"), texts)
    }

    @Test fun arrowsGoFromLineToLine() {
        show(Schema.PAGE, p("first line", "a"), Block.Divider(id = "d"), p("second line", "b"))
        click("a")
        press("a", listOf(Key.MoveEnd, Key.DirectionRight))
        assertEquals("b" to 0, cursor())
        press("b", Key.DirectionLeft)
        assertEquals("a" to 10, cursor())
        press("a", listOf(Key.MoveHome, Key.DirectionRight, Key.DirectionDown))
        assertEquals("b", cursor().first)
        assertTrue("keeps its place across", cursor().second in 1..2)
        press("b", Key.DirectionUp)
        assertEquals("a", cursor().first)
    }

    @Test fun shiftAndAnArrowTakeAWholeEmoji() {
        show(Schema.NOTE, p("a", "a"), p("😀b", "b"))
        click("a")
        press("a", Key.MoveEnd)
        field("a").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) } }
        rule.waitForIdle()
        press("a", Key.Backspace)
        assertEquals(listOf("ab"), texts)
    }

    @Test fun codeCanBeIndentedLeftAndRemoved() {
        show(Schema.PAGE, Block.CodeBlock(id = "c", code = "x"))
        click("c")
        press("c", listOf(Key.MoveHome, Key.Tab))
        assertEquals(listOf("    x"), texts)
        press("c", listOf(Key.MoveEnd, Key.DirectionDown))
        assertEquals(listOf("    x", ""), texts)
        assertEquals(state.blocks[1].id, cursor().first)
        press(state.blocks[1].id, Key.Backspace)
        assertEquals("c" to 5, cursor())
        press("c", List(6) { Key.Backspace })
        assertTrue(state.blocks.single() is Block.Paragraph)
    }

    @Test fun enterOnABlankLineLeavesCode() {
        show(Schema.PAGE, Block.CodeBlock(id = "c", code = "x"))
        click("c")
        press("c", listOf(Key.MoveEnd, Key.Enter, Key.Enter, Key.Enter))
        assertEquals(listOf("x", ""), texts)
    }

    @Test fun aPastedListIsAList() {
        show(Schema.NOTE, p("", "a"))
        click("a")
        field("a").performTextInput("- one\n- two\n- three")
        rule.waitForIdle()
        assertEquals(listOf("one", "two", "three"), texts)
        assertTrue(state.blocks.all { it is Block.ListItem })
        assertEquals("a" to 5, cursor())
        ctrl("a", Key.Z)
        assertEquals(listOf(""), texts)
    }

    @Test fun cutLinesComeBackWithTheirBulletsAndBold() {
        show(Schema.NOTE, li("one", "a"), Block.ListItem(id = "b", ordered = false, text = RichText("bold", listOf(Span(0, 4, PmMark("bold"))))))
        click("a")
        ctrl("a", Key.A)
        ctrl("a", Key.X)
        val id = state.blocks.single().id
        field(id).performTextInput(copied.last())
        rule.waitForIdle()
        assertEquals(listOf("one", "bold"), texts)
        assertTrue(state.blocks.all { it is Block.ListItem })
        assertEquals("bold", state.blocks[1].richText!!.spans.single().mark.type)
    }

    @Test fun anAddressCopiedHereStillBecomesTheLinkOfSelectedWords() {
        show(Schema.NOTE, p("https://a.example", "a"), p("words", "b"))
        click("a")
        field("a").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.MoveHome) } }
        press("a", Key.MoveHome)
        field("a").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.MoveEnd) } }
        rule.waitForIdle()
        ctrl("a", Key.C)
        click("b")
        press("b", Key.MoveHome)
        field("b").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.MoveEnd) } }
        rule.waitForIdle()
        field("b").performTextInput("https://a.example")
        rule.waitForIdle()
        assertEquals("words", texts[1])
        assertEquals("link", state.blocks[1].richText!!.spans.single().mark.type)
    }

    @Test fun tabMovesEverySelectedItem() {
        show(Schema.NOTE, li("one", "a"), li("two", "b"), li("three", "c"))
        click("b")
        press("b", Key.MoveHome)
        field("b").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionDown); pressKey(Key.MoveEnd) } }
        rule.waitForIdle()
        press("b", Key.Tab)
        assertEquals(listOf(0, 1, 1), state.blocks.map { (it as Block.ListItem).depth })
        field("b").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        rule.waitForIdle()
        assertEquals(listOf(0, 0, 0), state.blocks.map { (it as Block.ListItem).depth })
    }

    @Test fun ctrlClickOpensALinkAndAClickDoesnt() {
        show(Schema.NOTE, linked())
        val on = Offset(20f, 12f)
        field("a").performMouseInput { click(on) }
        rule.waitForIdle()
        assertEquals(emptyList<String>(), opened)
        field("a").performKeyInput { keyDown(Key.CtrlLeft) }
        field("a").performMouseInput { click(on) }
        field("a").performKeyInput { keyUp(Key.CtrlLeft) }
        rule.waitForIdle()
        assertEquals(1, opened.size)
        assertTrue(opened.single(), opened.single().startsWith("https://a.example"))
    }

    @Test fun aSelectedLinkHasAnOpenButton() {
        show(Schema.NOTE, linked())
        click("a")
        ctrl("a", Key.A)
        rule.onNodeWithTag("mark-open-link", useUnmergedTree = true).performMouseInput { click() }
        rule.waitForIdle()
        assertEquals(1, opened.size)
    }

    @Test fun theLinkBoxStartsEmptyAndTakesOnlyAnAddress() {
        show(Schema.NOTE, p("words", "a"))
        click("a")
        ctrl("a", Key.A)
        rule.onNodeWithTag("mark-link", useUnmergedTree = true).performMouseInput { click() }
        rule.waitForIdle()
        val box = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("link-url")), useUnmergedTree = true)
        box.performTextInput("not a link")
        rule.onNodeWithTag("link-confirm", useUnmergedTree = true).performMouseInput { click() }
        rule.waitForIdle()
        rule.onNode(hasText("Add a web address, like omanote.com"), useUnmergedTree = true).assertExists()
        assertEquals(0, state.blocks[0].richText!!.spans.size)
        box.performTextReplacement("omanote.com")
        rule.onNodeWithTag("link-confirm", useUnmergedTree = true).performMouseInput { click() }
        rule.waitForIdle()
        assertEquals("https://omanote.com", (state.blocks[0].richText!!.spans.single().mark.attrs!!["href"] as JsonPrimitive).content.trimEnd('/'))
    }

    /** Everything in one picture, to look at: desktop/build/screenshots/editor. */
    @Test fun quotesAndListsAsDrawn() {
        show(
            Schema.PAGE, p("Before", "a"),
            Block.Quote(id = "q1", group = 1, text = RichText("A quote long enough to take a second line, so the bar beside it has to run down all of it without a break in the middle")),
            Block.Quote(id = "q2", group = 1, text = RichText("Its second paragraph")),
            Block.Quote(id = "q3", group = 2, text = RichText("Another quote")),
            li("item", "l"), Block.CodeBlock(id = "c", code = "if x\n    y"),
        )
        rule.waitForIdle()
        val dir = java.io.File("build/screenshots/editor").apply { mkdirs() }
        javax.imageio.ImageIO.write(rule.onNodeWithTag("card").captureToImage().toAwtImage(), "png", java.io.File(dir, "quotes.png"))
    }

    @Test fun aNoteReadsLikeTheEditorDrewIt() {
        rule.setContent {
            OmanoteTheme(dark = false) {
                Box(Modifier.testTag("card").width(560.dp).background(com.iambishistha.omanote.ui.theme.Omanote.colors.surfaceRaised).padding(16.dp)) {
                    com.iambishistha.omanote.ui.components.NotePreview("I &lt;3 this, ~~gone~~ and ***both***, `code`, [words](https://a.example) https://b.example/x #tag\n\n- one\n  its second line\n  - inside\n- two\n\n1. first\n2. second\n\nafter")
                }
            }
        }
        rule.waitForIdle()
        val dir = java.io.File("build/screenshots/editor").apply { mkdirs() }
        javax.imageio.ImageIO.write(rule.onNodeWithTag("card").captureToImage().toAwtImage(), "png", java.io.File(dir, "note-read.png"))
    }
}
