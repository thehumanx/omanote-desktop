package com.iambishistha.omanote.desktop.files

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.transfer.FilePlaceEntity
import com.iambishistha.omanote.data.transfer.FileAccess
import com.iambishistha.omanote.data.transfer.FileStat
import com.iambishistha.omanote.data.transfer.moveToFreeName
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.iambishistha.omanote.data.files.FileShelf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.file.Files

/** Reads files to send where they are. A location is an absolute path. */
class DesktopFileAccess : FileAccess {
    override suspend fun stat(location: String): FileStat? = withContext(Dispatchers.IO) {
        val f = File(location)
        if (!f.isFile || !f.canRead()) null
        else FileStat(f.name, runCatching { Files.probeContentType(f.toPath()) }.getOrNull() ?: "application/octet-stream", f.length(), f.lastModified())
    }

    override suspend fun open(location: String, from: Long): InputStream = withContext(Dispatchers.IO) {
        File(location).inputStream().also { input ->
            try { input.channel.position(from) } catch (e: Exception) { input.close(); throw e }
        }
    }
}

/** Card → Move to…: moves the file into [folder] and remembers it there. Null when it can't be found. */
suspend fun moveTo(db: OmanoteDb, fileId: String, folder: File): File? = withContext(Dispatchers.IO) {
    val place = db.files().place(fileId) ?: return@withContext null
    val from = File(place.location)
    if (!from.isFile) return@withContext null
    if (from.parentFile == folder) return@withContext from
    moveToFreeName(from.toPath(), folder, from.name).also { db.files().claimPlace(FilePlaceEntity(fileId, it.path, it.length(), it.lastModified())) }
}

/** Ctrl+V, or Cmd+V on a Mac; with Shift it's a plain-text paste. */
fun isPaste(e: androidx.compose.ui.input.key.KeyEvent): Boolean =
    e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.V && !e.isShiftPressed && !e.isAltPressed &&
        (if (System.getProperty("os.name").orEmpty().startsWith("Mac")) e.isMetaPressed else e.isCtrlPressed)

/** Files on the computer, for their cards. A location is an absolute path. */
class DesktopFileShelf(private val db: OmanoteDb) : FileShelf {
    override suspend fun exists(location: String) = withContext(Dispatchers.IO) { File(location).isFile }
    override suspend fun unchanged(place: FilePlaceEntity) = withContext(Dispatchers.IO) {
        File(place.location).let { it.isFile && it.length() == place.size && it.lastModified() == place.modifiedAt }
    }
    override suspend fun open(location: String, mimeType: String): Boolean { openFile(File(location)); return true }
    override suspend fun delete(location: String) = withContext(Dispatchers.IO) { File(location).delete() }
    override fun showInFolder(location: String) = showInFolder(File(location))
    override suspend fun moveTo(fileId: String, folder: File) = runCatching { moveTo(db, fileId, folder) }.getOrNull() != null
}

private val PROGRAMS = setOf(
    "exe", "msi", "bat", "cmd", "com", "scr", "pif", "ps1", "vbs", "vbe", "js", "jse", "wsf", "hta", "lnk", "reg", "jar",
    "desktop", "sh", "run", "appimage", "app", "command", "pkg", "dmg",
)

/** Opening [file] would start a program: another device sent it, so it's shown in its folder instead. */
fun runsWhenOpened(file: File): Boolean = file.extension.lowercase() in PROGRAMS

/** Opens [file] with the app the system uses for it. */
fun openFile(file: File) = if (runsWhenOpened(file)) showInFolder(file) else system { os ->
    when (os) {
        Os.LINUX -> run("xdg-open", file.path)
        Os.MAC -> run("open", file.path)
        Os.WINDOWS -> java.awt.Desktop.getDesktop().open(file)
    }
}

/** Opens the file manager with [file] selected, or its folder where the file manager can't. */
fun showInFolder(file: File) = system { os ->
    when (os) {
        Os.LINUX -> {
            val shown = runCatching {
                ProcessBuilder(
                    "dbus-send", "--session", "--print-reply", "--reply-timeout=2000", "--dest=org.freedesktop.FileManager1",
                    "/org/freedesktop/FileManager1", "org.freedesktop.FileManager1.ShowItems", "array:string:${file.toURI().toASCIIString().replace(",", "%2C")}", "string:",
                ).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0
            }.getOrDefault(false)
            if (!shown) run("xdg-open", file.parent)
        }
        Os.MAC -> run("open", "-R", file.path)
        Os.WINDOWS -> run("explorer.exe", "/select,${file.path}")
    }
}

private enum class Os { LINUX, MAC, WINDOWS }

private fun run(vararg command: String) {
    ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
}

/** Off the window's thread: a system opener can wait on the app it starts (it froze omanote, 2026-12-22). */
private fun system(block: (Os) -> Unit) {
    val name = System.getProperty("os.name").orEmpty()
    val os = if (name.startsWith("Windows", ignoreCase = true)) Os.WINDOWS else if (name.startsWith("Mac", ignoreCase = true)) Os.MAC else Os.LINUX
    Thread({ runCatching { block(os) } }, "open-with-system").apply { isDaemon = true; start() }
}
