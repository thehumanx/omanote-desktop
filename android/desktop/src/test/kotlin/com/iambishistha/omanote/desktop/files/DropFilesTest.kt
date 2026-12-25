package com.iambishistha.omanote.desktop.files

import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.desktop.DesktopPlatform
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.desktop.shutdown
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.platform.filesIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.nio.file.Files

/** What a file manager puts on the clipboard or drags: a list of files, and their names as text. */
class FileList(private val files: List<File>) : Transferable {
    override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor, DataFlavor.stringFlavor)
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor in transferDataFlavors
    override fun getTransferData(flavor: DataFlavor): Any = when (flavor) {
        DataFlavor.javaFileListFlavor -> files
        DataFlavor.stringFlavor -> files.joinToString("\n")
        else -> throw UnsupportedFlavorException(flavor)
    }
}

/** Dropping files on the computer, and where received ones go (spec 2026-12-24-file-sending). */
class DropFilesTest {
    private val root = Files.createTempDirectory("drop").toFile()
    private fun file(name: String) = File(root, name).apply { writeText("hello") }

    @Test fun droppingTwoFilesMakesOneCard() {
        val graph = desktopGraph(File(root, "data").apply { mkdirs() })
        runBlocking {
            graph.container.db.sync().upsertPeer(PeerEntity("phone", "Phone", "", ByteArray(0), pairedAt = 1))
            val folder = File(root, "folder").apply { mkdirs() }
            graph.sendFiles.send(filesIn(FileList(listOf(file("a b.txt"), folder, file("ü.pdf")))))
            val sent = withTimeout(5_000) { graph.repos.files.observeLive().first { it.size == 2 } }
            assertEquals(1, sent.map { it.sendId }.distinct().size)
            assertEquals(setOf("a b.txt", "ü.pdf"), sent.map { it.name }.toSet())
            shutdown(graph)
        }
    }

    @Test fun theComputersFolderCanBeChanged() = runBlocking {
        val home = File(root, "home").apply { mkdirs() }
        val platform = DesktopPlatform(File(root, "data2").apply { mkdirs() }, home = home)
        assertEquals(File(home, "omanote"), platform.receivedFolder)
        val graph = desktopGraph(File(root, "data3").apply { mkdirs() })
        val inbox = platform.fileInbox(graph.container)
        val card = SentFile("id", "s", "a.txt", "text/plain", 3, "x", "y")
        suspend fun receive(): String { assertTrue(inbox.ready()); inbox.openPart(card, 0).use { it.write("abc".toByteArray()) }; return inbox.finish(card) }
        assertEquals(File(home, "omanote/a.txt").path, receive())
        val chosen = File(root, "chosen").apply { mkdirs() }
        com.iambishistha.omanote.data.prefs.UserSettingsStore(platform.preferences("omanote.settings")).update { it.copy(filesFolder = chosen.path) }
        assertEquals(File(chosen, "a.txt").path, receive())
        shutdown(graph)
    }
}
