package com.iambishistha.omanote.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilenameFilter
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

sealed interface DialogAnswer {
    data class Picked(val files: List<File>) : DialogAnswer
    data object Closed : DialogAnswer
    data object NoDialog : DialogAnswer
}

private val osName get() = System.getProperty("os.name").orEmpty()
private val home get() = System.getProperty("user.home").orEmpty()

/** The desktop's own dialogs on Linux, GNOME's then KDE's: Java has none for folders there, and its one for files can hang. */
private fun linux(zenity: List<String>, kdialog: List<String>): List<List<String>> =
    if (osName.startsWith("Linux")) listOf(listOf("zenity", "--file-selection") + zenity, listOf("kdialog") + kdialog) else emptyList()

internal fun askForFolder(title: String): List<File> = ask(
    linux(listOf("--directory", "--title=$title"), listOf("--title", title, "--getexistingdirectory", home)),
) { listOfNotNull(javaFolderDialog(title)) }

/** Kinds of file a dialog offers: "Pictures" and their endings. */
class FileKind(val name: String, val endings: Set<String>) {
    private val patterns = endings.flatMap { listOf("*.$it", "*.${it.uppercase()}") }.joinToString(" ")
    internal val zenity = listOf("--file-filter=$name | $patterns")
    internal val kdialog = listOf("$patterns|$name")
    internal val filter = FilenameFilter { _, n -> n.substringAfterLast('.').lowercase() in endings }
}

val PICTURES = FileKind("Pictures", setOf("png", "jpg", "jpeg", "webp", "gif", "avif"))

internal fun askForFile(title: String, kind: FileKind): List<File> = ask(
    linux(listOf("--title=$title") + kind.zenity, listOf("--title", title, "--getopenfilename", home) + kind.kdialog),
) { java.awt.FileDialog(null as java.awt.Frame?, title, java.awt.FileDialog.LOAD).apply { filenameFilter = kind.filter; isVisible = true }.files.toList() }

/** Where to save a file, starting from [name]. The dialog itself asks before replacing one. */
internal fun askWhereToSave(title: String, name: String): List<File> = ask(
    linux(listOf("--title=$title", "--save", "--confirm-overwrite", "--filename=$home/$name"), listOf("--title", title, "--getsavefilename", "$home/$name")),
) { java.awt.FileDialog(null as java.awt.Frame?, title, java.awt.FileDialog.SAVE).apply { file = name; isVisible = true }.files.toList() }

internal fun askForFiles(title: String, multiple: Boolean): List<File> = ask(
    linux(
        listOf("--title=$title") + if (multiple) listOf("--multiple", "--separator=\n") else emptyList(),
        listOf("--title", title) + (if (multiple) listOf("--multiple", "--separate-output") else emptyList()) + listOf("--getopenfilename", home),
    ),
) { java.awt.FileDialog(null as java.awt.Frame?, title, java.awt.FileDialog.LOAD).apply { isMultipleMode = multiple; isVisible = true }.files.toList() }

private fun ask(dialogs: List<List<String>>, java: () -> List<File>): List<File> = when (val answer = askWith(dialogs)) {
    is DialogAnswer.Picked -> answer.files
    DialogAnswer.Closed -> emptyList()
    DialogAnswer.NoDialog -> {
        var picked = emptyList<File>()
        javax.swing.SwingUtilities.invokeAndWait { picked = java() }
        picked
    }
}

/** Runs the first of [dialogs] that's installed and waits for its answer, a path on each line. */
fun askWith(dialogs: List<List<String>>): DialogAnswer {
    for (command in dialogs) {
        val dialog = try {
            ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        } catch (_: IOException) {
            continue
        }
        val paths = dialog.inputStream.bufferedReader().readLines().filter { it.isNotEmpty() }
        return if (dialog.waitFor() == 0 && paths.isNotEmpty()) DialogAnswer.Picked(paths.map(::File)) else DialogAnswer.Closed
    }
    return DialogAnswer.NoDialog
}

private val dialogOpen = AtomicBoolean()

/**
 * Opens a system dialog with [ask], away from the window's thread: a dialog waits for a person, and
 * omanote would be frozen behind it. One at a time, and the answer arrives even if they've moved to
 * another screen since.
 */
@Composable
fun rememberSystemDialog(ask: () -> List<File>, onPicked: (List<File>) -> Unit): () -> Unit {
    val latestAsk by rememberUpdatedState(ask)
    val latest by rememberUpdatedState(onPicked)
    val screen = rememberCoroutineScope()
    return remember {
        {
            if (dialogOpen.compareAndSet(false, true)) CoroutineScope(screen.coroutineContext.minusKey(Job)).launch {
                val files = try { withContext(Dispatchers.IO) { latestAsk() } } finally { dialogOpen.set(false) }
                if (files.isNotEmpty()) latest(files)
            }
        }
    }
}

/** macOS's own dialog; on Windows, Java's in Windows' style; the plain Java one when there's nothing else. */
private fun javaFolderDialog(title: String): File? {
    if (osName.startsWith("Mac")) {
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        return try {
            java.awt.FileDialog(null as java.awt.Frame?, title, java.awt.FileDialog.LOAD).apply { isVisible = true }.let { d -> d.file?.let { File(d.directory, it) } }
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    }
    if (osName.startsWith("Windows")) runCatching { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) }
    val chooser = javax.swing.JFileChooser().apply { dialogTitle = title; fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY }
    return if (chooser.showDialog(null, "Choose") == javax.swing.JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}
