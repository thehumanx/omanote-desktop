package com.iambishistha.omanote.data.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

object AndroidImageCodec : ImageCodec {
    override fun size(bytes: ByteArray): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }

    override fun encodeJpeg(bytes: ByteArray, width: Int, height: Int, quality: Float): ByteArray? = encode(bytes, width, height, Bitmap.CompressFormat.JPEG, (quality * 100).roundToInt())

    override fun encodePng(bytes: ByteArray, width: Int, height: Int): ByteArray? = encode(bytes, width, height, Bitmap.CompressFormat.PNG, 100)

    private fun encode(bytes: ByteArray, width: Int, height: Int, format: Bitmap.CompressFormat, quality: Int): ByteArray? {
        // Decode at no more than twice the target size: a 50 MP photo decoded whole is ~200 MB.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scaled = if (source.width == width && source.height == height) source else Bitmap.createScaledBitmap(source, width, height, true)
        try {
            return ByteArrayOutputStream().use { out ->
                scaled.compress(format, quality, out)
                out.toByteArray()
            }
        } finally {
            if (scaled !== source) scaled.recycle()
            source.recycle()
        }
    }
}

actual val platformImageCodec: ImageCodec get() = AndroidImageCodec
