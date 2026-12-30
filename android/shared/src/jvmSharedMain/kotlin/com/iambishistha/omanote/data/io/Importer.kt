package com.iambishistha.omanote.data.io

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.data.db.HistoryEntity
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.data.repo.RecordRepository
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.data.sync.Erased
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.domain.isTooLong
import com.iambishistha.omanote.domain.isValidRecurrenceRule
import com.iambishistha.omanote.domain.randomId
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.io.InputStream

sealed interface ImportResult {
    data class Done(val counts: Map<String, Int>, val skippedImages: Int, val warnings: List<String>) : ImportResult
    data class Invalid(val reason: String) : ImportResult
}

/**
 * Reads a web export (v2 `.zip` or v1 `.json`) into the database. The whole file is checked
 * before anything is written, then everything goes in one transaction: a problem anywhere
 * changes nothing. Rows upsert by id and a newer local edit wins, so importing twice is safe.
 */
/** How much an import will read: the file on disk, its data.json in memory, each image, and the number of parts. */
data class ImportLimits(
    val fileBytes: Long = 4L * 1024 * 1024 * 1024,
    val dataJsonBytes: Long = 96L * 1024 * 1024,
    val imageBytes: Long = 64L * 1024 * 1024,
    val entries: Int = 50_000,
)

class Importer(
    private val db: OmanoteDb,
    private val repos: Repositories,
    private val images: ImageStore,
    private val clock: Clock,
    private val limits: ImportLimits = ImportLimits(),
    /** Settings an Android export carries: applied once its data is in. */
    private val applySettings: (ExportSettings) -> Unit = {},
    /** Replaces the profile photo with the one an export carries. */
    private val restoreProfilePhoto: suspend (ByteArray) -> Unit = {},
) {

    /**
     * The file is copied to a temp file first, so only data.json is ever held in memory and
     * images go from the zip straight to disk. Anything over [limits], or a phone out of memory,
     * is refused as too large rather than crashing the app.
     */
    suspend fun import(input: InputStream): ImportResult {
        val temp = java.io.File.createTempFile("omanote-import", ".tmp")
        return try {
            try {
                temp.outputStream().use { out -> com.iambishistha.omanote.data.files.copyCapped(input, out, limits.fileBytes) }
            } catch (e: com.iambishistha.omanote.data.files.TooLargeException) {
                return ImportResult.Invalid(TOO_LARGE)
            } catch (e: IOException) {
                // A full phone fails while copying too: say so instead of blaming the file.
                val full = e.message?.contains("ENOSPC") == true || e.message?.contains("No space left", ignoreCase = true) == true ||
                    (temp.parentFile?.usableSpace ?: Long.MAX_VALUE) < 1024 * 1024
                return ImportResult.Invalid(if (full) "Not enough storage to import this file. Free up some space and try again." else "Couldn't read the file")
            }
            read(temp)
        } catch (e: OutOfMemoryError) {
            ImportResult.Invalid(TOO_LARGE)
        } finally {
            temp.delete()
        }
    }

    private suspend fun read(file: java.io.File): ImportResult {
        val head = ByteArray(4).also { b -> file.inputStream().use { it.read(b) } }
        val isZip = file.length() >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte()
        if (!isZip) {
            if (file.length() > limits.dataJsonBytes) return ImportResult.Invalid(TOO_LARGE)
            return parse(file.readText(), null)
        }
        val zip = try {
            java.util.zip.ZipFile(file)
        } catch (e: IOException) {
            return ImportResult.Invalid("Couldn't open the zip file")
        }
        return zip.use {
            if (it.size() > limits.entries) return@use ImportResult.Invalid(TOO_LARGE)
            val entry = it.getEntry("data.json") ?: return@use ImportResult.Invalid("The file has no data.json")
            val text = try {
                java.io.ByteArrayOutputStream().also { out -> it.getInputStream(entry).use { input -> com.iambishistha.omanote.data.files.copyCapped(input, out, limits.dataJsonBytes) } }.toString(Charsets.UTF_8.name())
            } catch (e: com.iambishistha.omanote.data.files.TooLargeException) {
                return@use ImportResult.Invalid(TOO_LARGE)
            } catch (e: IOException) {
                return@use ImportResult.Invalid("Couldn't open the zip file")
            }
            parse(text, it)
        }
    }

    private suspend fun parse(text: String, files: java.util.zip.ZipFile?): ImportResult {
        val root = try {
            Json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            return ImportResult.Invalid("Couldn't read the file as an omanote export")
        }
        if ((root["app"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull != "omanote") return ImportResult.Invalid("This isn't an omanote export")
        tooLong = 0
        return when (val version = (root["version"] as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull) {
            2 -> if (files == null) ImportResult.Invalid("Couldn't open the zip file") else importV2(root, files)
            1 -> importV1(root)
            else -> ImportResult.Invalid("Unsupported export version $version")
        }
    }

    // A row the file doesn't date takes the import's time and day, as the web's import does by re-creating it.
    private fun at(createdAt: Long) = if (createdAt > 0) createdAt else clock.now()

    /** The row's day; one that isn't a date (a screen would fail on it) is worked out again. */
    private fun dayOf(dateKey: String?, createdAt: Long) = dateKey?.takeIf(::isDateKey) ?: toDateKey(at(createdAt), clock.zone)

    private fun isDateKey(key: String) = runCatching { fromDateKey(key) }.isSuccess

    private fun readable(t: Todo) = t.copy(
        createdDateKey = dayOf(t.createdDateKey, t.createdAt),
        dueDateKey = t.dueDateKey?.takeIf(::isDateKey),
        dueTime = t.dueTime?.takeIf { time -> runCatching { java.time.LocalTime.parse(time) }.isSuccess },
        recurrence = t.recurrence?.takeIf(::isValidRecurrenceRule),
    )

    /** Pages and notes left out of this import because they're over the size limit. */
    private var tooLong = 0

    private fun tooLongWarning(): List<String> = when (tooLong) {
        0 -> emptyList()
        1 -> listOf("1 page or note was too long to import.")
        else -> listOf("$tooLong pages and notes were too long to import.")
    }

    private suspend fun importV2(root: JsonObject, files: java.util.zip.ZipFile): ImportResult {
        val data = try {
            ExportJson.decodeFromJsonElement(ExportV2Data.serializer(), root)
        } catch (e: Exception) {
            return ImportResult.Invalid("Couldn't read the file: ${e.message?.lineSequence()?.firstOrNull()}")
        }
        val imageList = data.images.orEmpty()
        for (image in imageList) if (files.getEntry(image.file) == null) return ImportResult.Invalid("Image ${image.file} is listed but missing")

        val staged = mutableListOf<Pair<String, ImageStore.Staged>>()
        try {
            for (image in imageList) {
                val entry = files.getEntry(image.file)
                staged += image.key to files.getInputStream(entry).use { images.stage(it, image.mimeType, limits.imageBytes) }
            }
        } catch (e: com.iambishistha.omanote.data.files.TooLargeException) {
            staged.forEach { images.discard(it.second) }
            return ImportResult.Invalid(TOO_LARGE)
        } catch (e: IOException) {
            staged.forEach { images.discard(it.second) }
            val mb = (imageList.sumOf { files.getEntry(it.file)?.size?.coerceAtLeast(0) ?: 0L } / 1_048_576) + 1
            return ImportResult.Invalid("Not enough storage to import the images (needs $mb MB)")
        }

        val counts = linkedMapOf<String, Int>()
        val replaced = mutableListOf<java.io.File>()
        try {
            db.transaction {
                counts["todoFolders"] = repos.todoFolders.mergeIn(data.todoFolders.orEmpty(), TodoFolder::id) { it.updatedAt }
                counts["noteFolders"] = repos.noteFolders.mergeIn(data.noteFolders.orEmpty(), NoteFolder::id) { it.updatedAt }
                counts["bookmarkCategories"] = repos.bookmarkCategories.mergeIn(data.bookmarkCategories.orEmpty(), BookmarkCategory::id) { it.updatedAt ?: it.createdAt }
                counts["todos"] = repos.todos.mergeIn(data.todos.orEmpty(), Todo::id, ::readable) { it.updatedAt }
                counts["notes"] = repos.notes.mergeIn(data.notes.orEmpty(), Note::id, { it.copy(createdDateKey = dayOf(it.createdDateKey, it.createdAt)) }) { it.updatedAt }
                counts["pages"] = repos.pages.mergeIn(data.pages.orEmpty(), Page::id, { it.copy(createdDateKey = dayOf(it.createdDateKey, it.createdAt)) }) { it.updatedAt }
                counts["bookmarks"] = repos.bookmarks.mergeIn(data.bookmarks.orEmpty(), Bookmark::id, { it.copy(createdDateKey = dayOf(it.createdDateKey, it.createdAt)) }) { it.updatedAt ?: it.createdAt }
                counts["events"] = repos.events.mergeIn(data.events.orEmpty(), EventEntry::id, { it.copy(createdDateKey = dayOf(it.createdDateKey, it.createdAt)) }) { it.updatedAt ?: it.createdAt }
                repos.shares.mergeIn(data.shares.orEmpty(), com.iambishistha.omanote.domain.share.PageShare::id) { it.updatedAt }
                data.history.orEmpty().forEach { db.history().upsert(HistoryEntity(it)) }
                counts["history"] = data.history.orEmpty().size
                for ((key, s) in staged) images.commit(key, s)?.let { replaced += it }
                counts["images"] = staged.size
            }
        } catch (e: Exception) {
            staged.forEach { images.discard(it.second) }
            if (e is kotlinx.coroutines.CancellationException) throw e
            return ImportResult.Invalid("Import failed: ${e.message}")
        }
        // Only now that the rows are in: the files the new images replaced.
        replaced.forEach { it.delete() }
        data.appSettings?.let { applySettings(it) }
        // A file without a photo leaves this phone's as it is. A bad photo isn't worth failing the import over.
        data.profilePhoto?.let { files.getEntry(it) }?.takeIf { it.size in 1..MAX_PROFILE_PHOTO_BYTES }?.let { entry ->
            try {
                restoreProfilePhoto(files.getInputStream(entry).use { it.readBytes() })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Kept as it was.
            }
        }
        val feeds = data.rssSubscriptions?.size ?: 0
        val warnings = tooLongWarning() + if (feeds > 0) listOf("$feeds RSS ${if (feeds == 1) "feed wasn't" else "feeds weren't"} imported: the Android app has no reader yet.") else emptyList()
        // History goes in straight through its table: give it change numbers so it reaches a paired device.
        repos.sync.backfill()
        return ImportResult.Done(counts, data.imageErrors.orEmpty().size, warnings)
    }

    /** Writes rows whose id is new, or whose updatedAt is newer than the stored copy. */
    private suspend fun <T : Any> RecordRepository<T>.mergeIn(rows: List<T>, id: (T) -> String, clean: (T) -> T = { it }, updated: (T) -> Long): Int {
        var written = 0
        for (row in rows) {
            if (isTooLong(row)) { tooLong++; continue }
            val existing = get(id(row))
            if (existing == null || updated(row) > updated(existing)) {
                // Emptied from Trash once: importing it is asking for it back, here and on paired devices.
                Erased.forget(db, repos.sync, kind, id(row))
                writeVerbatim(clean(row))
                written++
            }
        }
        return written
    }

    private suspend fun importV1(root: JsonObject): ImportResult {
        val data = try {
            ExportJson.decodeFromJsonElement(V1Data.serializer(), root)
        } catch (e: Exception) {
            return ImportResult.Invalid("Couldn't read the file: ${e.message?.lineSequence()?.firstOrNull()}")
        }
        val now = clock.now()
        val counts = linkedMapOf<String, Int>()
        // Read before the transaction: a live query inside one waits on the connection the
        // transaction holds (Room's multiplatform transactions), and never returns.
        val todoFolders = repos.todoFolders.observeLive().first().associateBy { it.name.trim().lowercase() }.toMutableMap()
        val noteFolders = repos.noteFolders.observeLive().first().associateBy { it.name.trim().lowercase() }.toMutableMap()
        val categories = repos.bookmarkCategories.observeLive().first().associateBy { it.name.trim().lowercase() }.toMutableMap()
        try {
            db.transaction {

                suspend fun todoFolder(name: String?, icon: String?): String? {
                    val key = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
                    return todoFolders.getOrPut(key) { TodoFolder(randomId(), name.trim(), icon, createdAt = now, updatedAt = now).also { repos.todoFolders.writeVerbatim(it) } }.id
                }
                suspend fun noteFolder(name: String?, icon: String?): String? {
                    val key = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
                    return noteFolders.getOrPut(key) { NoteFolder(randomId(), name.trim(), icon, createdAt = now, updatedAt = now).also { repos.noteFolders.writeVerbatim(it) } }.id
                }
                suspend fun category(name: String?, icon: String?): String {
                    val key = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return ""
                    return categories.getOrPut(key) { BookmarkCategory(randomId(), name.trim(), icon, createdAt = now, updatedAt = now).also { repos.bookmarkCategories.writeVerbatim(it) } }.id
                }

                data.todos.orEmpty().forEach { t ->
                    repos.todos.writeVerbatim(
                        readable(Todo(
                            id = randomId(), title = t.title, notes = t.notes, dueDateKey = t.dueDateKey, dueTime = t.dueTime, priority = t.priority,
                            status = t.status, createdAt = at(t.createdAt), updatedAt = at(t.createdAt), createdDateKey = dayOf(t.createdDateKey, t.createdAt),
                            folderId = todoFolder(t.folderName, t.folderIcon), folderName = t.folderName, recurrence = t.recurrence,
                            reminderEveryMinutes = t.reminderEveryMinutes, reminderUntil = t.reminderUntil,
                        )),
                    )
                }
                data.notes.orEmpty().forEach { n ->
                    if (isTooLong(n.body)) { tooLong++; return@forEach }
                    repos.notes.writeVerbatim(
                        Note(id = randomId(), title = n.title, body = n.body, tags = n.tags, folderId = noteFolder(n.folderName, n.folderIcon), folderName = n.folderName, createdAt = at(n.createdAt), updatedAt = at(n.createdAt), createdDateKey = dayOf(n.createdDateKey, n.createdAt)),
                    )
                }
                data.pages.orEmpty().forEach { p ->
                    if (isTooLong(p.docJson)) { tooLong++; return@forEach }
                    repos.pages.writeVerbatim(Page(id = randomId(), title = p.title, docJson = p.docJson, preview = p.preview, hashtags = p.hashtags, createdAt = at(p.createdAt), updatedAt = at(p.createdAt), createdDateKey = dayOf(p.createdDateKey, p.createdAt)))
                }
                data.bookmarks.orEmpty().forEach { b ->
                    repos.bookmarks.writeVerbatim(
                        Bookmark(
                            id = randomId(), categoryId = category(b.categoryName, b.categoryIcon), url = b.url, title = b.title, siteName = b.siteName,
                            description = b.description, thumbnailUrl = b.thumbnailUrl, faviconUrl = b.faviconUrl, createdAt = at(b.createdAt), updatedAt = at(b.createdAt), createdDateKey = dayOf(b.createdDateKey, b.createdAt),
                        ),
                    )
                }
                data.events.orEmpty().forEach { e ->
                    repos.events.writeVerbatim(EventEntry(id = randomId(), label = e.label, notes = e.notes, loggedAt = if (e.loggedAt > 0) e.loggedAt else at(e.createdAt), createdAt = at(e.createdAt), updatedAt = at(e.createdAt), createdDateKey = dayOf(e.createdDateKey, e.createdAt)))
                }
                counts["todos"] = data.todos.orEmpty().size
                counts["notes"] = data.notes.orEmpty().count { !isTooLong(it.body) }
                counts["pages"] = data.pages.orEmpty().count { !isTooLong(it.docJson) }
                counts["bookmarks"] = data.bookmarks.orEmpty().size
                counts["events"] = data.events.orEmpty().size
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return ImportResult.Invalid("Import failed: ${e.message}")
        }
        repos.sync.backfill()
        return ImportResult.Done(
            counts, 0,
            tooLongWarning() + listOf("This is an older export with no record ids: importing it again adds duplicates, and todo and bookmark blocks in pages aren't linked to their rows."),
        )
    }

    private companion object {
        const val TOO_LARGE = "This export is too large to import on this phone"
    }
}
