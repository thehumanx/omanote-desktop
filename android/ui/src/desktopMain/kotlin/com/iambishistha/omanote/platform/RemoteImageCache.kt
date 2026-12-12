package com.iambishistha.omanote.platform

import java.io.File
import java.security.MessageDigest

/**
 * Pictures fetched from the web (link preview images, site icons), kept on disk by their address
 * so a restart draws them without fetching them again. Past [maxBytes] the least recently used go.
 */
class RemoteImageCache(private val dir: File, private val maxBytes: Long = 100L * 1024 * 1024) {
    /** The stored bytes for [url], or [fetch]'s, which are then stored. Null when the fetch gets nothing. */
    fun get(url: String, fetch: () -> ByteArray?): ByteArray? {
        val file = File(dir, fileName(url))
        if (file.isFile) {
            runCatching { file.readBytes() }.getOrNull()?.let { bytes ->
                file.setLastModified(System.currentTimeMillis())
                return bytes
            }
        }
        val bytes = fetch() ?: return null
        runCatching {
            dir.mkdirs()
            // Written beside and moved into place: a crash mid-write never leaves half a picture.
            val part = File.createTempFile("image", ".part", dir)
            part.writeBytes(bytes)
            if (!part.renameTo(file)) part.delete()
            prune()
        }
        return bytes
    }

    private fun prune() {
        val files = dir.listFiles { f -> f.isFile && !f.name.endsWith(".part") }?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        for (f in files) {
            total += f.length()
            if (total > maxBytes) f.delete()
        }
    }

    private fun fileName(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Where [RemoteImage] keeps web pictures; the desktop app sets it at startup. Null keeps them in memory only. */
object RemoteImages {
    @Volatile var cache: RemoteImageCache? = null
}
