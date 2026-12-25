package com.iambishistha.omanote.data.inbox

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

private val SAVE_ID = Regex("[A-Za-z0-9-]{8,64}")
private val DAY_KEY = Regex("\\d{4}-\\d{2}-\\d{2}")
private val WEB_LINK = Regex("^https?://\\S", RegexOption.IGNORE_CASE)

/** Something saved in the browser. [id] becomes the item's own, so a save that comes twice is one item. */
@Serializable
data class InboxSave(
    val id: String,
    /** "note", "bookmark" or "todo". */
    val type: String,
    val text: String? = null,
    val url: String? = null,
    val folderId: String? = null,
    /** The folder's name as the browser knew it: finds it when [folderId] is gone, or names a new one. */
    val folderName: String? = null,
    val savedAt: Long,
    /** The day it was saved, where it was saved. */
    val dateKey: String,
) {
    /** Why this can't be an item, or null when it can. The id is part of a file's name, so its letters matter. */
    fun problem(): String? = when {
        !SAVE_ID.matches(id) -> "id"
        savedAt <= 0 -> "savedAt"
        !DAY_KEY.matches(dateKey) -> "dateKey"
        type == "bookmark" -> if (url != null && WEB_LINK.containsMatchIn(url)) null else "url"
        type == "note" || type == "todo" -> if (text.isNullOrBlank()) "text" else null
        else -> "type"
    }
}

@Serializable data class InboxFolder(val id: String, val name: String, val icon: String? = null)

/** The folders a save can go in, for the browser's list. */
@Serializable data class InboxFolders(val notes: List<InboxFolder>, val bookmarks: List<InboxFolder>, val todos: List<InboxFolder>)

/**
 * The folder where a browser's saves wait for omanote (spec 2026-12-24-extension-to-app). The helper
 * writes here and never opens the database; the running app reads. Each file appears whole or not at all.
 */
class Inbox(dataDir: File) {
    private val dir = File(dataDir, "inbox")
    private val unread = File(dir, "unread")
    private val folderList = File(dir, "folders.json")

    fun put(save: InboxSave) {
        save.problem()?.let { throw IllegalArgumentException(it) }
        write(File(dir, "%013d-%s.json".format(save.savedAt, save.id)), json.encodeToString(InboxSave.serializer(), save))
    }

    /** Saves waiting, oldest first. */
    fun waiting(): List<File> = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && f.name != folderList.name }.orEmpty().sortedBy { it.name }

    /** Null when it isn't a save omanote can use. */
    fun read(file: File): InboxSave? = runCatching { json.decodeFromString(InboxSave.serializer(), file.readText()) }.getOrNull()?.takeIf { it.problem() == null }

    fun done(file: File) { Files.deleteIfExists(file.toPath()) }

    /** Kept, out of the way, so nothing saved is thrown away unseen. */
    fun setAside(file: File) {
        unread.mkdirs()
        Files.move(file.toPath(), File(unread, file.name).toPath(), REPLACE_EXISTING)
    }

    fun writeFolders(folders: InboxFolders) = write(folderList, json.encodeToString(InboxFolders.serializer(), folders))

    fun folders(): InboxFolders? = runCatching { json.decodeFromString(InboxFolders.serializer(), folderList.readText()) }.getOrNull()

    private fun write(to: File, text: String) {
        dir.mkdirs()
        // What someone saved is theirs to read, on a computer with other accounts too. (Windows keeps its own rules.)
        runCatching { Files.setPosixFilePermissions(dir.toPath(), PosixFilePermissions.fromString("rwx------")) }
        val part = File(dir, "${UUID.randomUUID()}.tmp")
        try {
            part.createNewFile()
            runCatching { Files.setPosixFilePermissions(part.toPath(), PosixFilePermissions.fromString("rw-------")) }
            // On the disk before anyone is told it's safe: the browser lets go of its copy on that word.
            FileOutputStream(part).use { it.write(text.toByteArray()); it.fd.sync() }
            Files.move(part.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            part.delete()
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}
