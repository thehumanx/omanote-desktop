package com.iambishistha.omanote.data.files

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import kotlin.math.roundToInt

/** The desktop's image codec: Skia decodes and scales, then encodes JPEG, as BitmapFactory does on the phone. */
object SkiaImageCodec : ImageCodec {
    override fun size(bytes: ByteArray): Pair<Int, Int>? =
        runCatching { Image.makeFromEncoded(bytes) }.getOrNull()?.let { if (it.width > 0 && it.height > 0) it.width to it.height else null }

    override fun encodeJpeg(bytes: ByteArray, width: Int, height: Int, quality: Float): ByteArray? = encode(bytes, width, height, EncodedImageFormat.JPEG, (quality * 100).roundToInt())

    override fun encodePng(bytes: ByteArray, width: Int, height: Int): ByteArray? = encode(bytes, width, height, EncodedImageFormat.PNG, 100)

    private fun encode(bytes: ByteArray, width: Int, height: Int, format: EncodedImageFormat, quality: Int): ByteArray? {
        val source = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.drawImageRect(source, org.jetbrains.skia.Rect.makeWH(source.width.toFloat(), source.height.toFloat()), org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()), org.jetbrains.skia.SamplingMode.LINEAR, null, true)
        return surface.makeImageSnapshot().encodeToData(format, quality)?.bytes
    }
}

actual val platformImageCodec: ImageCodec get() = SkiaImageCodec
