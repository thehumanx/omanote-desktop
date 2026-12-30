package com.iambishistha.omanote.data.files

import com.iambishistha.omanote.domain.randomId
import kotlin.math.roundToInt

/** What a page image import came to: stored under a key, or refused with the web's message. */
sealed interface ImportResult {
    data class Stored(val key: String, val bytes: Long, val optimized: Boolean) : ImportResult
    data class Refused(val message: String) : ImportResult
}

/** Decoding and JPEG encoding, behind a seam so the size rules can be tested without real pixels. */
interface ImageCodec {
    fun size(bytes: ByteArray): Pair<Int, Int>?
    fun encodeJpeg(bytes: ByteArray, width: Int, height: Int, quality: Float): ByteArray?
    /** Keeps what's see-through; for small pictures. Null where it can't. */
    fun encodePng(bytes: ByteArray, width: Int, height: Int): ByteArray? = null
}



/** Target for what's kept on the phone (MAX_UPLOAD_BYTES on the web). */
const val MAX_IMAGE_STORE_BYTES = 800 * 1024

/** The hard ceiling even after compressing (MAX_IMAGE_BYTES). */
private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
private val ALLOWED = setOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/avif")

/** A picked image into the page image store, following src/lib/page-images.ts. */
class ImageImport(private val store: ImageStore, private val codec: ImageCodec = platformImageCodec) {
    /** Decoding, compressing and writing run on the IO pool, never the main thread; a failed write is refused, not thrown. */
    suspend fun import(bytes: ByteArray, mimeType: String): ImportResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            importHere(bytes, mimeType)
        } catch (e: java.io.IOException) {
            android.util.Log.w("omanote", "Couldn't save an image", e)
            ImportResult.Refused("Couldn't save that image. Free up some space and try again.")
        } catch (e: OutOfMemoryError) {
            android.util.Log.w("omanote", "Image too big to decode", e)
            ImportResult.Refused("That image is too big to add. Try a smaller one.")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("omanote", "Couldn't add an image", e)
            ImportResult.Refused("Try another image.")
        }
    }

    private suspend fun importHere(bytes: ByteArray, mimeType: String): ImportResult {
        if (mimeType !in ALLOWED) return ImportResult.Refused("That kind of image can't be added.")
        var data = bytes
        var type = mimeType
        var optimized = false
        if (bytes.size > MAX_IMAGE_STORE_BYTES) {
            if (mimeType == "image/gif") return ImportResult.Refused("That GIF is over 800 KB. Make it smaller first.")
            data = compress(bytes) ?: return ImportResult.Refused("Try another image.")
            type = "image/jpeg"
            optimized = true
        }
        if (data.size > MAX_IMAGE_BYTES) return ImportResult.Refused("It's too big, even made smaller.")
        val key = randomId()
        store.put(key, data, type)
        return ImportResult.Stored(key, data.size.toLong(), optimized)
    }

    /** compressImage: down to 2000px, then quality 0.85 falling by 0.15 to 0.4, then 80% sizes; six tries at most. */
    private fun compress(bytes: ByteArray): ByteArray? {
        var (width, height) = codec.size(bytes) ?: return null
        var quality = 0.85f
        val longest = maxOf(width, height)
        if (longest > 2000) {
            val scale = 2000f / longest
            width = (width * scale).roundToInt()
            height = (height * scale).roundToInt()
        }
        var last: ByteArray? = null
        repeat(6) {
            val out = codec.encodeJpeg(bytes, width, height, quality) ?: return null
            last = out
            if (out.size <= MAX_IMAGE_STORE_BYTES) return out
            if (quality > 0.4f) {
                quality -= 0.15f
            } else {
                width = (width * 0.8f).roundToInt()
                height = (height * 0.8f).roundToInt()
            }
        }
        return last
    }
}


/** The platform's image decoder and JPEG encoder (Android's BitmapFactory; Skia on desktop). */
expect val platformImageCodec: ImageCodec
