package com.iambishistha.omanote.data.io

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.collectImageKeys
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes the same v2 `.zip` the web app exports: `data.json` with every live record (the
 * trash is left out, as on the web) and each image a live page references, plus readable copies
 * (`omanote.html`, `bookmarks.html` and `markdown/`, spec 2026-11-20-android-readable-export).
 */
class Exporter(
    private val db: OmanoteDb,
    private val images: ImageStore,
    private val clock: Clock,
    /** The app's settings to carry in the file (null: none). */
    private val settings: () -> com.iambishistha.omanote.domain.UserSettings? = { null },
    /** The profile photo's file to carry in the zip (null: none). */
    private val profilePhoto: () -> java.io.File? = { null },
) {
    private val extensions = mapOf("image/png" to "png", "image/jpeg" to "jpg", "image/webp" to "webp", "image/gif" to "gif", "image/avif" to "avif")

    /**
     * Writes the export. Images are copied from their files straight into the zip, one at a time,
     * so a large library never sits in memory. Returns how many images it couldn't find.
     */
    suspend fun export(out: OutputStream): Int {
        val pages = db.pages().all().map { it.row }.filter { it.deletedAt == null }
        val exportImages = mutableListOf<ExportImage>()
        val errors = mutableListOf<ExportImageError>()
        val files = mutableListOf<Pair<String, java.io.File>>()
        for (key in collectImageKeys(pages.map { it.docJson })) {
            val row = db.images().get(key)
            val file = images.fileFor(key)
            if (row == null || file == null) {
                // Listed rather than dropped, so the export says what it couldn't include.
                errors += ExportImageError(key, "missing")
                continue
            }
            val name = "images/${exportImages.size}.${extensions[row.mimeType] ?: "bin"}"
            exportImages += ExportImage(key, name, row.mimeType, file.length())
            files += name to file
        }
        val photo = profilePhoto()
        val data = ExportV2Data(
            exportedAt = Instant.ofEpochMilli(clock.now()).toString(),
            todos = db.todos().all().map { it.row }.filter { it.deletedAt == null },
            todoFolders = db.todoFolders().all().map { it.row }.filter { it.deletedAt == null },
            notes = db.notes().all().map { it.row }.filter { it.deletedAt == null },
            noteFolders = db.noteFolders().all().map { it.row }.filter { it.deletedAt == null },
            pages = pages,
            bookmarks = db.bookmarks().all().map { it.row }.filter { it.deletedAt == null },
            bookmarkCategories = db.bookmarkCategories().all().map { it.row }.filter { it.deletedAt == null },
            events = db.events().all().map { it.row }.filter { it.deletedAt == null },
            history = db.history().all().map { it.row },
            files = db.files().all().map { it.row }.filter { it.deletedAt == null }.map { ExportFile(it.name, it.size, it.createdAt) },
            shares = db.shares().all().map { it.row }.filter { it.deletedAt == null }.ifEmpty { null },
            images = exportImages,
            imageErrors = errors,
            appSettings = settings()?.let { ExportSettings.of(it) },
            profilePhoto = photo?.let { PROFILE_PHOTO_ENTRY },
        )
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(ExportJson.encodeToString(ExportV2Data.serializer(), data).toByteArray())
            zip.closeEntry()
            for ((name, file) in files) {
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            // Readable copies beside data.json: a page to look at and Markdown files (import ignores them).
            zip.putNextEntry(ZipEntry(READABLE_HTML_ENTRY))
            zip.write(readableHtml(data, clock.zone).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(BOOKMARKS_HTML_ENTRY))
            zip.write(bookmarksHtml(data).toByteArray())
            zip.closeEntry()
            for ((name, text) in readableMarkdown(data, clock.zone)) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            if (photo != null) {
                zip.putNextEntry(ZipEntry(PROFILE_PHOTO_ENTRY))
                photo.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return errors.size
    }
}

/** Where an export keeps the profile photo. */
const val PROFILE_PHOTO_ENTRY = "profile/photo.jpg"

/** The most a profile photo in an import may be: it's saved at 384px, so anything near this is not one. */
const val MAX_PROFILE_PHOTO_BYTES = 8L * 1024 * 1024
