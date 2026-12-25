package com.iambishistha.omanote.desktop.inbox

import com.iambishistha.omanote.data.inbox.InboxActions
import com.iambishistha.omanote.data.inbox.InboxSave
import com.iambishistha.omanote.data.trash.TrashPurger
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.domain.FixedClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files
import java.time.ZoneId

class InboxActionsTest {
    // Two days after the saves below.
    private val clock = FixedClock(1_798_243_200_000, ZoneId.of("UTC"))
    private val graph = desktopGraph(Files.createTempDirectory("omanote").toFile(), clock = clock)
    private val inbox = InboxActions(graph.container.db, graph.noteActions, graph.todoActions, graph.bookmarkActions)
    private val at = 1_798_070_400_000
    private val day = "2026-12-24"

    @After fun close() { runBlocking { graph.stopWork() }; graph.container.db.close() }

    private fun save(id: String, type: String, text: String? = null, url: String? = null, folderId: String? = null, folderName: String? = null) =
        InboxSave("save-$id-0000", type, text, url, folderId, folderName, at, day)

    @Test fun aNoteATodoAndABookmarkArrive() = runBlocking {
        assertNull(inbox.add(save("n", "note", "Hello")))
        assertNull(inbox.add(save("t", "todo", "Book the train")))
        assertEquals("save-b-0000", inbox.add(save("b", "bookmark", url = "https://example.com/a"))!!.id)
        val note = graph.repos.notes.get("save-n-0000")!!
        assertEquals(listOf("Hello", day, at), listOf(note.body, note.createdDateKey, note.createdAt))
        val todo = graph.repos.todos.get("save-t-0000")!!
        assertEquals(listOf("Book the train", day, day, at), listOf(todo.title, todo.createdDateKey, todo.dueDateKey, todo.createdAt))
        val link = graph.repos.bookmarks.get("save-b-0000")!!
        assertEquals(listOf("https://example.com/a", day, at), listOf(link.url, link.createdDateKey, link.createdAt))
    }

    @Test fun theSameSaveTwiceIsOneItem() = runBlocking {
        val s = save("n", "note", "Hello")
        inbox.add(s)
        graph.repos.notes.upsert(graph.repos.notes.get(s.id)!!.copy(body = "Changed since"))
        inbox.add(s)
        assertEquals("Changed since", graph.repos.notes.get(s.id)!!.body)
        val b = save("b", "bookmark", url = "https://example.com")
        val added = (1..6).map { async(Dispatchers.IO) { inbox.add(b) } }.awaitAll()
        assertEquals("only the first makes it", 1, added.count { it != null })
        assertEquals(1, graph.container.db.bookmarks().all().size)
    }

    @Test fun aDeletedOneStaysDeleted() = runBlocking {
        for (s in listOf(save("n", "note", "Hello"), save("t", "todo", "Do"), save("b", "bookmark", url = "https://example.com"))) inbox.add(s)
        graph.noteActions.delete("save-n-0000"); graph.todoActions.delete("save-t-0000"); graph.bookmarkActions.delete("save-b-0000")
        suspend fun again() { inbox.add(save("n", "note", "Hello")); inbox.add(save("t", "todo", "Do")); inbox.add(save("b", "bookmark", url = "https://example.com")) }
        again()
        assertNotNull(graph.repos.notes.get("save-n-0000")!!.deletedAt)
        assertNotNull(graph.repos.todos.get("save-t-0000")!!.deletedAt)
        assertNotNull(graph.repos.bookmarks.get("save-b-0000")!!.deletedAt)
        TrashPurger(graph.container.db, graph.container.images, clock).empty()
        again()
        assertNull(graph.repos.notes.get("save-n-0000"))
        assertNull(graph.repos.todos.get("save-t-0000"))
        assertNull(graph.repos.bookmarks.get("save-b-0000"))
    }

    @Test fun aFolderIsFoundByIdThenByNameThenMade() = runBlocking {
        val ideas = graph.noteFolderActions.create("Ideas")
        inbox.add(save("1", "note", "a", folderId = ideas.id, folderName = "Old name"))
        inbox.add(save("2", "note", "b", folderName = "ideas"))
        inbox.add(save("3", "note", "c", folderName = "New one"))
        assertEquals(ideas.id, graph.repos.notes.get("save-1-0000")!!.folderId)
        assertEquals(ideas.id, graph.repos.notes.get("save-2-0000")!!.folderId)
        assertEquals("New one", graph.repos.notes.get("save-3-0000")!!.folderName)
        val work = graph.folderActions.create("Work")
        inbox.add(save("4", "todo", "d", folderId = work.id, folderName = "Work"))
        assertEquals(work.id, graph.repos.todos.get("save-4-0000")!!.folderId)
        val read = graph.bookmarkCategoryActions.create("Reading")
        inbox.add(save("5", "bookmark", url = "https://example.com", folderId = read.id, folderName = "Reading"))
        assertEquals(read.id, graph.repos.bookmarks.get("save-5-0000")!!.categoryId)
    }

    @Test fun aDeletedFolderFallsBackToItsName() = runBlocking {
        inbox.add(save("1", "note", "a", folderId = "gone", folderName = "Ideas"))
        inbox.add(save("2", "todo", "b", folderId = "gone", folderName = "Work"))
        inbox.add(save("3", "bookmark", url = "https://example.com", folderId = "gone", folderName = "Reading"))
        inbox.add(save("4", "note", "no name either", folderId = "gone"))
        assertEquals("Ideas", graph.repos.notes.get("save-1-0000")!!.folderName)
        assertEquals("Work", graph.repos.todos.get("save-2-0000")!!.folderName)
        assertEquals("Reading", category("save-3-0000"))
        assertNull(graph.repos.notes.get("save-4-0000")!!.folderId)
    }

    @Test fun withNoFolder() = runBlocking {
        inbox.add(save("1", "note", "a"))
        inbox.add(save("2", "todo", "b"))
        inbox.add(save("3", "bookmark", url = "https://youtu.be/x"))
        inbox.add(save("4", "bookmark", url = "https://example.com"))
        assertNull(graph.repos.notes.get("save-1-0000")!!.folderId)
        assertEquals("Others", graph.repos.todos.get("save-2-0000")!!.folderName)
        assertEquals("YouTube", category("save-3-0000"))
        assertEquals("Saved", category("save-4-0000"))
    }

    private suspend fun category(id: String) = graph.repos.bookmarkCategories.get(graph.repos.bookmarks.get(id)!!.categoryId)!!.name
}
