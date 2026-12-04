package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.ui.update.ReleaseAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Downloads [asset] into [dir], reporting progress, and keeps it only if its size and SHA-256 match
 * the signed manifest. A truncated or altered file is deleted and gives null.
 */
suspend fun downloadVerified(http: OkHttpClient, asset: ReleaseAsset, dir: File, onProgress: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
    dir.mkdirs()
    val file = File(dir, asset.url.substringAfterLast('/').ifBlank { "omanote-update" })
    val ok = runCatching {
        http.newCall(Request.Builder().url(asset.url).build()).execute().use { response ->
            if (!response.isSuccessful) return@runCatching false
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            response.body!!.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        // More than the manifest promised: a broken or hostile server. Stop before it fills the disk.
                        if (total + n > asset.size) return@runCatching false
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        total += n
                        if (asset.size > 0) onProgress((total.toFloat() / asset.size).coerceAtMost(1f))
                    }
                }
            }
            total == asset.size && digest.digest().joinToString("") { "%02x".format(it) }.equals(asset.sha256, ignoreCase = true)
        }
    }.getOrDefault(false)
    if (ok) file else { file.delete(); null }
}

/** Whether [file] is still exactly [asset]: checked again just before installing, not only while downloading. */
fun fileMatches(file: File, asset: ReleaseAsset): Boolean = runCatching {
    if (file.length() != asset.size) return@runCatching false
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    digest.digest().joinToString("") { "%02x".format(it) }.equals(asset.sha256, ignoreCase = true)
}.getOrDefault(false)

/**
 * A fresh folder for a download that only this user can open (0700 where the system has POSIX
 * permissions): the shared temp folder would let another user swap the file before it's installed.
 */
fun privateDownloadDir(): File {
    val posix = java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")
    val path = if (posix) {
        java.nio.file.Files.createTempDirectory("omanote-update", java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")))
    } else {
        java.nio.file.Files.createTempDirectory("omanote-update")
    }
    return path.toFile()
}
