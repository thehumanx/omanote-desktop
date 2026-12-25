package com.iambishistha.omanote.desktop.files

import com.iambishistha.omanote.AppContainer
import com.iambishistha.omanote.data.sync.Discovery
import com.iambishistha.omanote.data.sync.Found
import com.iambishistha.omanote.data.sync.PairResult
import com.iambishistha.omanote.data.transfer.FileTransfers
import com.iambishistha.omanote.data.transfer.PickedFile
import com.iambishistha.omanote.data.transfer.PlainFileInbox
import com.iambishistha.omanote.desktop.desktopContainer
import com.iambishistha.omanote.desktop.sync.DesktopSync
import com.iambishistha.omanote.domain.SentFile
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

/** Received files on the computer: where they land, and never over anything (spec 2026-12-24-file-sending). */
class DesktopFilesTest {
    private val root = Files.createTempDirectory("files").toFile()
    private val home = File(root, "omanote")
    private var chosen: File? = null
    private val inbox = PlainFileInbox(home) { chosen }
    private val access = DesktopFileAccess()

    @After fun close() { root.deleteRecursively() }

    private fun card(name: String = "a.txt", id: String = "id-1") = SentFile(id, "s", name, "text/plain", 3, "x", "y")
    private suspend fun write(f: SentFile, text: String, from: Long = 0) = inbox.openPart(f, from).use { it.write(text.toByteArray()) }

    @Test fun anUnfinishedFileHasThePartName() = runBlocking {
        assertTrue(inbox.ready())
        write(card(), "abc")
        assertEquals(listOf(true), home.list()!!.map { it.startsWith("a.txt.") && it.endsWith(".omanote-part") })
        assertEquals(3, inbox.partSize(card()))
        val at = inbox.finish(card())
        assertEquals(File(home, "a.txt").path, at)
        assertEquals(listOf("a.txt"), home.list()!!.toList())
        assertEquals("abc", File(at).readText())
    }

    @Test fun aPartIsCarriedOnWith() = runBlocking {
        inbox.ready()
        write(card(), "abcdef")
        write(card(), "XY", from = 4)
        assertEquals("abcdXY", File(inbox.finish(card())).readText())
        write(card(id = "id-2"), "long text"); write(card(id = "id-2"), "new")
        assertEquals("new", File(inbox.finish(card(id = "id-2"))).readText())
    }

    @Test fun aNameTakenWhileReceivingIsNotOverwritten() = runBlocking {
        inbox.ready()
        write(card(), "new")
        File(home, "a.txt").writeText("mine")
        assertEquals("a (2).txt", File(inbox.finish(card())).name)
        assertEquals("mine", File(home, "a.txt").readText())
    }

    @Test fun twoFilesWithOneNameDontShareAPart() = runBlocking {
        inbox.ready()
        write(card(id = "id-1"), "one"); write(card(id = "id-2"), "two")
        assertEquals("one", File(inbox.finish(card(id = "id-1"))).readText())
        assertEquals("two", File(inbox.finish(card(id = "id-2"))).readText())
    }

    @Test fun aBadNameOrIdStaysInTheFolder() = runBlocking {
        inbox.ready()
        val f = card(name = "../../evil.sh", id = "../../x")
        write(f, "abc")
        assertEquals(File(home, "evil.sh").path, inbox.finish(f))
        assertEquals(listOf("omanote"), root.list()!!.toList())
    }

    @Test fun aMissingChosenFolderIsNotCreated() = runBlocking {
        chosen = File(root, "usb")
        assertFalse(inbox.ready())
        assertFalse(chosen!!.exists())
        chosen!!.mkdir()
        assertTrue(inbox.ready())
        write(card(), "abc")
        assertEquals(chosen, File(inbox.finish(card())).parentFile)
    }

    /** Another folder chosen while a file is arriving is for the next one; this one is finished where it was begun. */
    @Test fun aFileIsFinishedInTheFolderItWasBegunIn() = runBlocking {
        val next = File(root, "next").apply { mkdir() }
        inbox.ready()
        write(card(), "abc")
        chosen = next
        assertEquals(3, inbox.partSize(card()))
        write(card(), "def", from = 3)
        val at = File(inbox.finish(card()))
        assertEquals(File(home, "a.txt").path to "abcdef", at.path to at.readText())
        write(card(id = "id-2"), "new")
        assertEquals(next, File(inbox.finish(card(id = "id-2"))).parentFile)
    }

    @Test fun aFileWhoseFolderWentAwayGoesToTheOneChosenSince() = runBlocking {
        chosen = File(root, "usb").apply { mkdir() }
        write(card(), "abc")
        chosen!!.deleteRecursively()
        chosen = File(root, "next").apply { mkdir() }
        assertEquals(0, inbox.partSize(card()))
        write(card(), "abc")
        assertEquals(chosen, File(inbox.finish(card())).parentFile)
    }

    @Test fun anEditedOrReplacedFileIsNotUnchanged() = runBlocking {
        val c = desktopContainer(File(root, "shelf"))
        try {
            val f = File(root, "x.pdf").apply { writeText("12345"); setLastModified(1_000_000) }
            val shelf = DesktopFileShelf(c.db)
            val place = com.iambishistha.omanote.data.transfer.FilePlaceEntity("f", f.path, 5, 1_000_000)
            assertTrue(shelf.unchanged(place))
            f.setLastModified(2_000_000)
            assertFalse(shelf.unchanged(place))
            assertFalse(shelf.unchanged(place.copy(modifiedAt = 2_000_000, size = 6)))
            f.delete()
            assertFalse(shelf.unchanged(place))
        } finally { c.db.close() }
    }

    @Test fun aSymlinkedPartIsNotFollowed() = runBlocking {
        inbox.ready()
        val victim = File(root, "victim").apply { writeText("untouched") }
        write(card(), "x")
        val part = File(home, home.list()!!.single())
        part.delete()
        Files.createSymbolicLink(part.toPath(), victim.toPath())
        assertEquals(0, inbox.partSize(card()))
        write(card(), "abc")
        assertEquals("untouched", victim.readText())
        assertEquals("abc", File(inbox.finish(card())).readText())
    }

    @Test fun discardTakesOnlyThePart() = runBlocking {
        inbox.ready()
        File(home, "a.txt").writeText("mine")
        write(card(), "abc")
        // Even after the card was given another name.
        inbox.discard(card(name = "b.txt"))
        assertEquals(listOf("a.txt"), home.list()!!.toList())
    }

    @Test fun onlyAFileCanBeSent() = runBlocking {
        val f = File(root, "x.pdf").apply { writeText("0123456789") }
        assertEquals("x.pdf" to 10L, access.stat(f.path)!!.let { it.name to it.size })
        assertEquals("application/pdf", access.stat(f.path)!!.mimeType)
        assertEquals("6789", access.open(f.path, 6).use { it.readBytes().decodeToString() })
        assertNull(access.stat(root.path))
        assertNull(access.stat(File(root, "gone").path))
    }

    @Test fun movingKeepsTheCardPointingAtIt() = runBlocking {
        val c = desktopContainer(File(root, "app"))
        try {
            val from = File(root, "x.pdf").apply { writeText("moved") }
            val to = File(root, "work").apply { mkdir() }
            File(to, "x.pdf").writeText("mine")
            c.db.files().upsertPlace(com.iambishistha.omanote.data.transfer.FilePlaceEntity("f", from.path, 5, 1))
            assertEquals("x (2).pdf", moveTo(c.db, "f", to)!!.name)
            assertEquals(File(to, "x (2).pdf").path, c.db.files().place("f")!!.location)
            assertEquals("moved", File(to, "x (2).pdf").readText())
            assertEquals("mine", File(to, "x.pdf").readText())
            assertFalse(from.exists())
        } finally { c.db.close() }
    }

    /** A click on a received program shows where it is; it doesn't run it. */
    @Test fun programsAreShownNotRun() {
        for (n in listOf("setup.exe", "a.sh", "A.BAT", "x.desktop", "app.AppImage", "t.jar", "m.command")) assertTrue(n, runsWhenOpened(File(n)))
        for (n in listOf("a.pdf", "photo.jpg", "notes", "song.mp3", "sh")) assertFalse(n, runsWhenOpened(File(n)))
    }

    /** The whole way: paired over real TLS, sent from one folder, found in the other. */
    @Test fun aFileGoesBetweenTwoComputers() = runBlocking {
        class Computer(name: String) {
            val dir = File(root, name)
            val c: AppContainer = desktopContainer(dir)
            val folder = File(root, "$name-files")
            val found = MutableSharedFlow<Found>(replay = 1)
            @Volatile var port = 0
            val sync = DesktopSync(c, dir, discovery = {
                object : Discovery {
                    override fun advertise(deviceId: String, port: Int) { this@Computer.port = port }
                    override fun found() = found
                    override fun stop() {}
                }
            }, files = FileTransfers(c.db, c.repos, DesktopFileAccess(), PlainFileInbox(folder) { null }, c.clock::now))
        }
        val a = Computer("one"); val b = Computer("two")
        try {
            val open = a.sync.pairing().offer("127.0.0.1", 0)
            coroutineScope {
                val waiting = async { open.awaitPaired() }
                assertTrue(b.sync.pairing().accept(open.offer) is PairResult.Paired)
                withTimeout(10_000) { waiting.await() }
            }
            open.close()
            val content = Random(1).nextBytes(20_000_000)
            val original = File(root, "holiday.mp4").apply { writeBytes(content) }
            a.c.files.send(listOf(PickedFile(original.path, DesktopFileAccess().stat(original.path)!!)), b.c.repos.sync.deviceId(), "2026-12-24")
            a.sync.start(); b.sync.start()
            withTimeout(10_000) { while (a.port == 0 || b.port == 0) delay(10) }
            a.found.emit(Found(b.c.repos.sync.deviceId(), "127.0.0.1", b.port)); b.found.emit(Found(a.c.repos.sync.deviceId(), "127.0.0.1", a.port))
            withTimeout(20_000) { while (a.c.db.files().all().single().row.state != SentFile.DELIVERED || b.c.db.files().all().singleOrNull()?.row?.state != SentFile.DELIVERED) delay(20) }
            assertArrayEquals(content, File(b.folder, "holiday.mp4").readBytes())
            assertTrue(original.exists())
        } finally {
            a.sync.closeAndWait(); b.sync.closeAndWait(); a.c.db.close(); b.c.db.close()
        }
    }
}
