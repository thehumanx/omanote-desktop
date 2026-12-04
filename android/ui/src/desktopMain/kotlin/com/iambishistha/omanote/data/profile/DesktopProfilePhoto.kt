package com.iambishistha.omanote.data.profile

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.iambishistha.omanote.ProfilePhotoFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.File

/** The profile photo's side, as on the phone. */
private const val SIZE = 384

/**
 * The desktop's profile photo, as the phone keeps it: a square JPEG from the middle of the picked
 * picture, [SIZE] across, at `profile/photo.jpg` in the data folder. It never syncs; the export
 * carries it.
 */
class DesktopProfilePhoto(dir: File) : ProfilePhotoFiles {
    private val file = File(dir, "profile/photo.jpg")
    private val _photo = MutableStateFlow<ImageBitmap?>(null)
    val photo: StateFlow<ImageBitmap?> = _photo

    override suspend fun load() = withContext(Dispatchers.IO) {
        if (_photo.value == null && file.exists()) _photo.value = runCatching { Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap() }.getOrNull()
    }

    override fun savedFile(): File? = file.takeIf { it.exists() }

    /** Crops, shrinks and saves [bytes]; false when they aren't a picture. */
    override suspend fun setFromBytes(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val source = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return@withContext false
        if (source.width <= 0 || source.height <= 0) return@withContext false
        val side = minOf(source.width, source.height)
        val from = Rect.makeXYWH(((source.width - side) / 2).toFloat(), ((source.height - side) / 2).toFloat(), side.toFloat(), side.toFloat())
        val surface = Surface.makeRasterN32Premul(SIZE, SIZE)
        surface.canvas.drawImageRect(source, from, Rect.makeWH(SIZE.toFloat(), SIZE.toFloat()), SamplingMode.LINEAR, null, true)
        val square = surface.makeImageSnapshot()
        val jpeg = square.encodeToData(EncodedImageFormat.JPEG, 90)?.bytes ?: return@withContext false
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(jpeg)
        if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
        _photo.value = square.toComposeImageBitmap()
        true
    }

    fun remove() {
        file.delete()
        _photo.value = null
    }
}
