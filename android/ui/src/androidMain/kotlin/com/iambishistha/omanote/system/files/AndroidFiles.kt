package com.iambishistha.omanote.system.files

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.transfer.FileAccess
import com.iambishistha.omanote.data.transfer.FileInbox
import com.iambishistha.omanote.data.transfer.FileStat
import com.iambishistha.omanote.data.transfer.PlainFileInbox
import com.iambishistha.omanote.data.transfer.safeFileName
import com.iambishistha.omanote.domain.SentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * True for a file another app handed over. A plain path, or omanote's own provider, is refused: a share
 * can name anything, and omanote reading its own database for another app would send it off the phone.
 */
fun Context.isAnotherAppsFile(uri: Uri): Boolean =
    uri.scheme == ContentResolver.SCHEME_CONTENT && uri.authority?.substringAfterLast('@')?.startsWith("$packageName.") == false

/** Reads files to send where they are. A location is a content address, readable while Android lets omanote. */
class AndroidFileAccess(private val context: Context) : FileAccess {
    private val resolver get() = context.contentResolver

    private fun address(location: String): Uri? = Uri.parse(location).takeIf(context::isAnotherAppsFile)

    override suspend fun stat(location: String): FileStat? = withContext(Dispatchers.IO) {
        val uri = address(location) ?: return@withContext null
        // Providers are other apps' code: whatever one throws, the file can't be read.
        runCatching {
            resolver.query(uri, null, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                fun column(name: String) = c.getColumnIndex(name).takeIf { it >= 0 && !c.isNull(it) }
                FileStat(
                    name = column(OpenableColumns.DISPLAY_NAME)?.let(c::getString) ?: "file",
                    mimeType = resolver.getType(uri) ?: "application/octet-stream",
                    size = column(OpenableColumns.SIZE)?.let(c::getLong)?.takeIf { it >= 0 },
                    modifiedAt = column(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let(c::getLong),
                )
            }
        }.getOrNull()
    }

    override suspend fun open(location: String, from: Long): InputStream = withContext(Dispatchers.IO) {
        val uri = address(location) ?: throw IOException("Not a file omanote may read")
        val input = try { resolver.openInputStream(uri) } catch (e: IOException) { throw e } catch (e: Exception) { throw IOException(e) } ?: throw IOException("Nothing there")
        try { input.apply { pass(from) } } catch (e: Exception) { input.close(); throw e }
    }

    /** Jumps ahead where the file allows it, reads past where it doesn't. */
    private fun InputStream.pass(count: Long) {
        var left = count
        var canJump = true
        val unused = ByteArray(64 * 1024)
        while (left > 0) {
            val jumped = if (canJump) try { skip(left) } catch (_: IOException) { 0 } else 0
            if (jumped > 0) { left -= jumped; continue }
            canJump = false
            val n = read(unused, 0, minOf(left, unused.size.toLong()).toInt())
            if (n < 0) return
            left -= n
        }
    }

    /** Asks Android to remember access to [uri] after omanote closes. False when the app it came from doesn't allow that. */
    fun keepAccess(uri: Uri): Boolean = runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess && hasLastingAccess(uri)

    fun hasLastingAccess(uri: Uri): Boolean = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    fun releaseAccess(uri: Uri) { runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }

    /**
     * Gives back access no card needs any more, then the oldest finished files' until [limit] are held:
     * past 512, Android drops some itself, and could pick a file still waiting to go.
     */
    suspend fun releaseUnused(db: OmanoteDb, limit: Int = MAX_HELD, now: Long = System.currentTimeMillis()) {
        val held = resolver.persistedUriPermissions.sortedBy { it.persistedTime }
        val states = db.files().all().associate { it.row.id to it.row.state }
        val used = db.files().places().groupBy({ it.location }, { states[it.fileId] })
        val (known, unknown) = held.partition { it.uri.toString() in used }
        // One picked a moment ago may not have its card yet.
        val erased = unknown.filter { now - it.persistedTime > JUST_PICKED_MS }
        val finished = known.filter { SentFile.OPEN !in used.getValue(it.uri.toString()) }
        (erased + finished.take((held.size - erased.size - limit).coerceAtLeast(0))).forEach { releaseAccess(it.uri) }
    }

    private companion object {
        const val MAX_HELD = 500
        const val JUST_PICKED_MS = 10 * 60_000L
    }
}

/** Received files go to Downloads/omanote. */
class AndroidFileInbox(context: Context) : FileInbox by (
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) DownloadsInbox(context)
    else PlainFileInbox(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "omanote")) { null }
)

/**
 * Android's shared Downloads: a file is hidden from other apps ("pending") until it's whole, and Android
 * numbers a name that's taken. It also clears away parts left for a week; those start again.
 */
@RequiresApi(Build.VERSION_CODES.Q)
private class DownloadsInbox(private val context: Context) : FileInbox {
    private val resolver get() = context.contentResolver

    /** Which download is a card's part. Not backed up: on another phone the same address is another file. */
    private fun note(file: SentFile) = File(File(context.noBackupFilesDir, "incoming"), file.id.filter { it.isLetterOrDigit() || it == '-' }.take(60).ifEmpty { "file" })
    private fun part(file: SentFile): Uri? = note(file).takeIf { it.isFile }?.readText()?.let(Uri::parse)
    private fun openPart(uri: Uri): ParcelFileDescriptor? = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()

    override suspend fun ready(): Boolean = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED

    override suspend fun freeBytes(): Long = withContext(Dispatchers.IO) { Environment.getExternalStorageDirectory().usableSpace }

    override suspend fun partSize(file: SentFile): Long = withContext(Dispatchers.IO) {
        part(file)?.let(::openPart)?.use { it.statSize }?.coerceAtLeast(0) ?: 0
    }

    override suspend fun openPart(file: SentFile, from: Long): OutputStream = withContext(Dispatchers.IO) {
        val there = part(file)?.let(::openPart)
        if (there == null && from > 0) throw IOException("The part is gone")
        val out = ParcelFileDescriptor.AutoCloseOutputStream(there ?: openPart(create(file)) ?: throw IOException("Downloads can't be written to"))
        try { out.channel.truncate(from).position(from) } catch (e: Exception) { out.close(); throw e }
        out
    }

    /** Android numbers a name that's taken, but gives up after 32 ("Failed to build unique file"): from there omanote does. */
    private fun <T> numbering(name: String, use: (String) -> T): T = try { use(name) } catch (e: IllegalStateException) {
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "omanote")
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val free = (33..9_999).asSequence().map { "${name.substring(0, dot)} ($it)${name.substring(dot)}" }.firstOrNull { !File(folder, it).exists() } ?: throw e
        use(free)
    }

    private fun create(file: SentFile): Uri {
        val name = safeFileName(file.name)
        // The type follows the name: with one that doesn't match, Android adds an ending of its own.
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
        val uri = numbering(name) { free -> resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, free)
            put(MediaStore.MediaColumns.MIME_TYPE, type)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/omanote")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) } ?: throw IOException("Downloads can't be written to")
        note(file).apply { parentFile?.mkdirs() }.writeText(uri.toString())
        return uri
    }

    override suspend fun finish(file: SentFile): String = withContext(Dispatchers.IO) {
        val uri = part(file) ?: throw IOException("The part is gone")
        val name = safeFileName(file.name)
        val shown = numbering(name) { free ->
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0); if (free != name) put(MediaStore.MediaColumns.DISPLAY_NAME, free) }, null, null)
        }
        if (shown == 0) throw IOException("The part is gone")
        note(file).delete()
        uri.toString()
    }

    override suspend fun discard(file: SentFile) = withContext(Dispatchers.IO) {
        part(file)?.let { runCatching { resolver.delete(it, null, null) } }
        note(file).delete()
        Unit
    }
}
