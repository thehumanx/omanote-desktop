package com.iambishistha.omanote.data.files

import com.iambishistha.omanote.data.db.ImageEntity
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.randomId
import java.io.File

/**
 * Page images as files in the app's private folder, keyed by the page's objectKey.
 * Writes go to a temp file and are renamed into place, so a failed write leaves nothing.
 */
class ImageStore(
    private val dir: File,
    private val db: OmanoteDb,
    private val clock: Clock,
    /** Test hook: runs after the bytes are written, before the rename. */
    internal val beforeRename: () -> Unit = {},
) {
    private val extensions = mapOf("image/png" to "png", "image/jpeg" to "jpg", "image/webp" to "webp", "image/gif" to "gif", "image/avif" to "avif")

    suspend fun put(key: String, bytes: ByteArray, mimeType: String): ImageEntity {
        dir.mkdirs()
        val name = "${randomId()}.${extensions[mimeType] ?: "bin"}"
        val temp = File(dir, "$name.tmp")
        val target = File(dir, name)
        try {
            temp.writeBytes(bytes)
            beforeRename()
            if (!temp.renameTo(target)) error("Couldn't move the image into place")
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
        db.images().get(key)?.let { File(dir, it.file).delete() }
        val row = ImageEntity(key, name, mimeType, bytes.size.toLong(), clock.now())
        db.images().upsert(row)
        return row
    }

    /** A file written but not yet recorded: [commit] it inside the import's transaction, or [discard] it. */
    class Staged internal constructor(internal val temp: File, internal val name: String, internal val mimeType: String, internal val size: Long)

    fun stage(bytes: ByteArray, mimeType: String): Staged = stage(bytes.inputStream(), mimeType, Long.MAX_VALUE)

    /** Writes [input] (at most [maxBytes]) to a temp file without holding it in memory. */
    fun stage(input: java.io.InputStream, mimeType: String, maxBytes: Long): Staged {
        dir.mkdirs()
        val name = "${randomId()}.${extensions[mimeType] ?: "bin"}"
        val temp = File(dir, "$name.tmp")
        val size = try {
            temp.outputStream().use { out -> copyCapped(input, out, maxBytes) }
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
        return Staged(temp, name, mimeType, size)
    }

    /**
     * Moves a staged file into place and records it. The file it replaces is returned, not
     * deleted: the caller deletes it once its transaction has committed, so a rollback never
     * leaves rows pointing at files that are gone.
     */
    suspend fun commit(key: String, staged: Staged): File? {
        beforeRename()
        if (!staged.temp.renameTo(File(dir, staged.name))) error("Couldn't move the image into place")
        val replaced = db.images().get(key)?.let { File(dir, it.file) }
        db.images().upsert(ImageEntity(key, staged.name, staged.mimeType, staged.size, clock.now()))
        return replaced
    }

    fun discard(staged: Staged) {
        staged.temp.delete()
        File(dir, staged.name).delete()
    }

    suspend fun fileFor(key: String): File? = db.images().get(key)?.let { File(dir, it.file) }?.takeIf { it.exists() }

    suspend fun delete(key: String) {
        db.images().get(key)?.let { File(dir, it.file).delete() }
        db.images().delete(key)
    }

    suspend fun keys(): List<String> = db.images().all().map { it.key }

    /**
     * Deletes temp files left by an import or photo save that never finished (the app was closed
     * or killed mid-way). Run at start-up, before anything can be writing one.
     */
    fun sweepTemporary() {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".tmp") }?.forEach { it.delete() }
    }
}

/** Too big to read: an export's file or one of its parts is over its limit. */
class TooLargeException(message: String) : java.io.IOException(message)

/** Copies at most [max] bytes; more than that throws [TooLargeException]. */
internal fun copyCapped(input: java.io.InputStream, out: java.io.OutputStream, max: Long): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(buffer)
        if (n < 0) return total
        total += n
        if (total > max) throw TooLargeException("over $max bytes")
        out.write(buffer, 0, n)
    }
}
