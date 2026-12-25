package com.iambishistha.omanote.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.File

/**
 * Small versions of picture files for the file cards. A phone's photo takes about 50 MB once opened up,
 * so they're opened one at a time and only the small copy is kept, the last [KEPT] of them.
 */
internal object Thumbnails {
    private const val SIZE = 480f
    private const val KEPT = 100
    /** Past this it isn't a photo worth reading whole for a tile. */
    private const val LARGEST_FILE = 60L * 1024 * 1024
    private val one = Mutex()
    private val kept = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, ImageBitmap>) = size > KEPT
    }

    fun ready(path: String): ImageBitmap? = synchronized(kept) { kept[path] }

    /** Null when it isn't a picture this computer can read (HEIC, say). */
    suspend fun load(path: String): ImageBitmap? = one.withLock {
        ready(path) ?: withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.isFile || file.length() > LARGEST_FILE) null else runCatching { small(file.readBytes()) }.getOrNull()
        }?.also { synchronized(kept) { kept[path] = it } }
    }

    private fun small(bytes: ByteArray): ImageBitmap = Image.makeFromEncoded(bytes).use { full ->
        val scale = minOf(1f, SIZE / minOf(full.width, full.height))
        val w = (full.width * scale).toInt().coerceAtLeast(1)
        val h = (full.height * scale).toInt().coerceAtLeast(1)
        Surface.makeRasterN32Premul(w, h).use { s ->
            s.canvas.drawImageRect(full, Rect.makeWH(full.width.toFloat(), full.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()), SamplingMode.MITCHELL, null, true)
            s.makeImageSnapshot().use { it.toComposeImageBitmap() }
        }
    }
}
