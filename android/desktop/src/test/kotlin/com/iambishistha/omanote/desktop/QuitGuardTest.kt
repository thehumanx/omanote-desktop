package com.iambishistha.omanote.desktop

import com.iambishistha.omanote.domain.MAX_TEXT_BYTES
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** Closing with something typed that can't be saved says so first. */
class QuitGuardTest {
    private val said = mutableListOf<String>()
    private var now = 0L

    @Test fun closesAtOnceWhenEverythingIsSaved() = runTest {
        assertTrue(QuitGuard({ null }, { said += it }, { now }).mayClose())
        assertEquals(emptyList<String>(), said)
    }

    @Test fun theFirstCloseSaysWhyAndASecondLeaves() = runTest {
        val guard = QuitGuard({ "Too long." }, { said += it }, { now })
        assertFalse(guard.mayClose())
        assertEquals(listOf("Too long. Or close omanote again to leave anyway."), said)
        now += 5_000
        assertTrue(guard.mayClose())
    }

    @Test fun muchLaterItSaysSoAgain() = runTest {
        val guard = QuitGuard({ "Too long." }, { said += it }, { now })
        assertFalse(guard.mayClose())
        now += 60_000
        assertFalse(guard.mayClose())
        assertEquals(2, said.size)
    }

    @Test fun aSaveThatHangsDoesntKeepTheWindowOpen() = runTest {
        assertTrue(QuitGuard({ awaitCancellation() }, { said += it }, { now }).mayClose())
    }

    @Test fun aSaveThatBreaksDoesntKeepTheWindowOpen() = runTest {
        assertTrue(QuitGuard({ error("a bug") }, { said += it }, { now }).mayClose())
    }

    @Test fun aNoteOrPageOverTheLimitIsReportedUntilItsShorter() = runBlocking {
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile())
        try {
            val note = graph.noteActions.create(com.iambishistha.omanote.data.note.NewNote("old", "2026-11-07"))
            val editing = graph.noteEdits.of(note)
            editing.state = com.iambishistha.omanote.ui.notes.noteEditorState("a".repeat(MAX_TEXT_BYTES + 1))
            assertTrue(graph.saveOpenEditors()!!.startsWith("This note is too long"))
            editing.state = com.iambishistha.omanote.ui.notes.noteEditorState("short")
            assertNull(graph.saveOpenEditors())
            val open = graph.openPage(graph.pageActions.create("2026-11-07").id).first
            withTimeout(5_000) { while (!open.loaded.value) delay(10) }
            val first = open.editor.value
            val block = first.blocks.first() as com.iambishistha.omanote.editor.model.Block.Paragraph
            open.onEdit(first.copy(blocks = listOf(block.copy(text = block.text.copy(text = "a".repeat(MAX_TEXT_BYTES + 1))))))
            assertTrue(graph.saveOpenEditors()!!.startsWith("This page is too long"))
            open.onEdit(first)
            assertNull(graph.saveOpenEditors())
        } finally { shutdown(graph) }
    }
}
