package com.iambishistha.omanote.desktop.inbox

import com.iambishistha.omanote.data.inbox.Inbox
import com.iambishistha.omanote.data.inbox.InboxActions
import com.iambishistha.omanote.data.inbox.InboxSave
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.domain.Bookmark
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class InboxWatcherTest {
    private val dir = Files.createTempDirectory("omanote").toFile()
    private val graph = desktopGraph(dir)
    private val inbox = Inbox(dir)
    private val actions = InboxActions(graph.container.db, graph.noteActions, graph.todoActions, graph.bookmarkActions)
    private val bookmarks = mutableListOf<Bookmark>()
    private var unread = 0
    private var add: suspend (InboxSave) -> Bookmark? = actions::add
    private val watcher = InboxWatcher(inbox, graph.repos, graph.container.scope, { add(it) }, onBookmark = { bookmarks += it }, onUnread = { unread++ })

    @After fun close() { runBlocking { watcher.closeAndWait(); graph.stopWork() }; graph.container.db.close(); dir.deleteRecursively() }

    private fun note(id: String, at: Long = 1_000) = InboxSave("save-$id-0000", "note", text = "Hello $id", savedAt = at, dateKey = "2026-12-24")
    private suspend fun within(ms: Long, until: suspend () -> Boolean) = withTimeoutOrNull(ms) { while (!until()) delay(20); true } == true
    private suspend fun here(id: String) = graph.repos.notes.get("save-$id-0000") != null

    @Test fun whatWaitedArrivesAtStart() = runBlocking {
        inbox.put(note("1")); inbox.put(note("2", 2_000))
        inbox.put(InboxSave("save-b-0000", "bookmark", url = "https://example.com", savedAt = 3_000, dateKey = "2026-12-24"))
        watcher.start()
        assertTrue(within(2_000) { here("1") && here("2") && bookmarks.size == 1 })
        assertTrue(within(500) { inbox.waiting().isEmpty() })
    }

    @Test fun aSaveWhileOpenArrivesWithinTwoSeconds() = runBlocking {
        watcher.start()
        delay(300)
        inbox.put(note("1"))
        assertTrue(within(2_000) { here("1") })
    }

    @Test fun aBadFileIsSetAsideAndTheNextArrives() = runBlocking {
        File(dir, "inbox").mkdirs()
        File(dir, "inbox/0000000000001-bad.json").writeText("{ nonsense")
        inbox.put(note("1"))
        watcher.drain()
        assertTrue(here("1"))
        assertEquals(1, unread)
        assertTrue(File(dir, "inbox/unread/0000000000001-bad.json").isFile)
        watcher.drain()
        assertEquals("said once", 1, unread)
    }

    @Test fun aFileStaysUntilItsItemIsSaved() = runBlocking {
        inbox.put(note("1")); inbox.put(note("2", 2_000))
        add = { s -> if (s.id == "save-1-0000") error("disk") else actions.add(s) }
        watcher.drain()
        assertEquals(listOf("save-1-0000"), inbox.waiting().map { inbox.read(it)!!.id })
        assertTrue("the next one isn't held up", here("2"))
        add = actions::add
        watcher.drain()
        assertTrue(here("1") && inbox.waiting().isEmpty())
    }

    @Test fun aSaveThatKeepsFailingIsTriedLessAndLessWhileOthersStillArrive() = runBlocking {
        inbox.put(note("1"))
        var tries = 0
        var broken = true
        add = { s -> if (s.id == "save-1-0000" && broken) { tries++; error("disk") } else actions.add(s) }
        // A look each second, for a minute: at 0, 2, 6, 14 and 30 seconds (then 62).
        for (second in 0L..60L) watcher.look(second * 1_000)
        assertEquals(5, tries)
        inbox.put(note("2", 2_000))
        watcher.look(61_000)
        assertTrue("a new save doesn't wait for it", here("2"))
        assertEquals(5, tries)
        broken = false
        watcher.look(120_000)
        assertTrue(here("1") && inbox.waiting().isEmpty())
    }

    @Test fun theFolderListFollowsTheFolders() = runBlocking {
        watcher.start()
        assertTrue("written even when there are none", within(2_000) { inbox.folders() != null })
        val f = graph.noteFolderActions.create("Ideas", icon = "leaf")
        graph.folderActions.create("Work")
        graph.bookmarkCategoryActions.create("Reading")
        assertTrue(within(2_000) { inbox.folders()?.let { l -> l.notes.map { it.name } == listOf("Ideas") && l.todos.any { it.name == "Work" } && l.bookmarks.any { it.name == "Reading" } } == true })
        assertEquals("leaf", inbox.folders()!!.notes.single().icon)
        assertNotNull(f)
        graph.noteFolderActions.delete(f.id)
        assertTrue(within(2_000) { inbox.folders()!!.notes.isEmpty() })
    }
}
