package com.iambishistha.omanote.system.share

import com.iambishistha.omanote.data.files.ImageCodec
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.data.files.platformImageCodec
import com.iambishistha.omanote.data.share.SharePictures
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.share.CleanPicture
import com.iambishistha.omanote.domain.share.cleanPicture
import com.iambishistha.omanote.system.calendar.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.roundToInt

/** A shared page's pictures: its own from this device, and saved links' from where they are ([client] refuses private addresses). */
class DeviceSharePictures(private val images: ImageStore, private val client: OkHttpClient, private val codec: ImageCodec = platformImageCodec, private val previews: suspend (String) -> LinkPreview? = { null }) : SharePictures {
    override suspend fun preview(address: String): LinkPreview? = previews(address)

    override suspend fun own(objectKey: String): CleanPicture? = withContext(Dispatchers.IO) {
        val bytes = images.fileFor(objectKey)?.let { runCatching { it.readBytes() }.getOrNull() } ?: return@withContext null
        cleanPicture(bytes) ?: redraw(bytes, Int.MAX_VALUE)
    }

    override suspend fun remote(address: String): CleanPicture? {
        synchronized(kept) { if (address in kept) return kept[address] }
        val picture = withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url(address).build()).await().use { if (it.isSuccessful) it.body?.bytes() else null }?.let(::small)
            } catch (_: java.io.IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null // Not a web address.
            }
        }
        // One that failed is asked for again next time; the page goes out without it meanwhile.
        if (picture != null) synchronized(kept) { kept[address] = picture }
        return picture
    }

    private fun small(bytes: ByteArray): CleanPicture? {
        val (width) = codec.size(bytes) ?: return null
        if (width <= MAX_WIDTH && bytes.size <= MAX_KEPT_AS_IS) cleanPicture(bytes)?.let { return it }
        return redraw(bytes, MAX_WIDTH)
    }

    /** Drawn again: nothing but the picture is left. Small ones (site icons) keep their see-through parts. */
    private fun redraw(bytes: ByteArray, maxWidth: Int): CleanPicture? {
        val (width, height) = codec.size(bytes) ?: return null
        val scale = minOf(1f, maxWidth.toFloat() / width)
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        val drawn = (if (maxOf(w, h) <= ICON) codec.encodePng(bytes, w, h) else null) ?: codec.encodeJpeg(bytes, w, h, 0.85f)
        return drawn?.let(::cleanPicture)
    }

    /** The last ones fetched, so an edit to the page doesn't fetch them all again. */
    private val kept = object : LinkedHashMap<String, CleanPicture>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CleanPicture>) = size > 64
    }

    private companion object {
        const val MAX_WIDTH = 800
        const val MAX_KEPT_AS_IS = 300 * 1024
        const val ICON = 256
    }
}
