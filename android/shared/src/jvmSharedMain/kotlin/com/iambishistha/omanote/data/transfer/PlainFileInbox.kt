package com.iambishistha.omanote.data.transfer

import com.iambishistha.omanote.domain.SentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.util.concurrent.ConcurrentHashMap

/**
 * Received files go to the folder chosen in Settings, or [default] (~/omanote, or Downloads/omanote on Android 8 and 9), which is made when
 * first needed. A chosen one never is: it may be a drive that isn't plugged in. An unfinished file is
 * "invoice.pdf.<id>.omanote-part" beside where it will be.
 */
class PlainFileInbox(private val default: File, private val chosen: () -> File?) : FileInbox {
    private fun folder() = chosen() ?: default
    private fun usable(folder: File) = folder.isDirectory && folder.canWrite()

    /** Where each unfinished file was begun: another folder chosen meanwhile is for the next one. */
    private val begun = ConcurrentHashMap<String, File>()
    private fun folderOf(file: SentFile): File = begun[file.id]?.takeIf(::usable) ?: folder()

    override suspend fun ready(): Boolean = withContext(Dispatchers.IO) {
        if (chosen() == null) default.mkdirs()
        usable(folder())
    }

    override suspend fun freeBytes(): Long = withContext(Dispatchers.IO) { folder().usableSpace }

    /** The card's id marks its part, so two files with one name don't share it. It came from another device: letters and digits only. */
    private fun ending(file: SentFile) = "." + file.id.filter { it.isLetterOrDigit() || it == '-' }.take(40) + PART
    private fun part(file: SentFile): Path = File(folderOf(file), safeFileName(file.name) + ending(file)).toPath()

    override suspend fun partSize(file: SentFile): Long = withContext(Dispatchers.IO) {
        part(file).let { if (Files.isRegularFile(it, NOFOLLOW_LINKS)) Files.size(it) else 0 }
    }

    override suspend fun openPart(file: SentFile, from: Long): OutputStream = withContext(Dispatchers.IO) {
        folderOf(file).let { begun[file.id] = it }
        val part = part(file)
        // A link in its place could point anywhere: the link goes, what it points at is left alone.
        if (Files.isSymbolicLink(part)) Files.delete(part)
        val channel = FileChannel.open(part, setOf(CREATE, WRITE, NOFOLLOW_LINKS))
        try { channel.truncate(from).position(from) } catch (e: Exception) { channel.close(); throw e }
        Channels.newOutputStream(channel)
    }

    override suspend fun finish(file: SentFile): String = withContext(Dispatchers.IO) {
        moveToFreeName(part(file), folderOf(file), safeFileName(file.name)).path.also { begun -= file.id }
    }

    override suspend fun discard(file: SentFile) = withContext(Dispatchers.IO) {
        // By id, as the card may have another name by now.
        val ending = ending(file)
        folderOf(file).listFiles { _, name -> name.endsWith(ending) }?.forEach { Files.deleteIfExists(it.toPath()) }
        begun -= file.id
    }

    private companion object { const val PART = ".omanote-part" }
}

/** Moves [from] into [folder] as [name], or the next free name; never over a file, even one made this moment. */
fun moveToFreeName(from: Path, folder: File, name: String): File {
    while (true) {
        val to = File(folder, freeName(name) { Files.exists(File(folder, it).toPath(), NOFOLLOW_LINKS) })
        try {
            // A hard link fails when the name is taken, in one step; a plain move could write over it.
            // Some drives (USB sticks) have none, and another drive can't: there, move.
            val linked = try { Files.createLink(to.toPath(), from); true } catch (e: FileAlreadyExistsException) { throw e } catch (_: Exception) { false }
            if (linked) Files.delete(from) else Files.move(from, to.toPath())
            return to
        } catch (_: FileAlreadyExistsException) {
            continue
        }
    }
}
