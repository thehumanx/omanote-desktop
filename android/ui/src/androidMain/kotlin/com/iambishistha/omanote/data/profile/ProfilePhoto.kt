package com.iambishistha.omanote.data.profile

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** The saved photo's side, in pixels: sharp on the 72dp Settings avatar at xxxhdpi (288px), small on disk. */
const val PROFILE_PHOTO_SIZE = 384

/**
 * The user's profile photo, kept on this phone only (filesDir/profile/photo.jpg): a square crop from
 * the middle of what they picked or took, [PROFILE_PHOTO_SIZE] across. It never syncs; the export
 * carries it, so moving phones keeps it. [photo] is null until one is set.
 */
class ProfilePhoto(dir: File) : com.iambishistha.omanote.ProfilePhotoFiles {
    private val file = File(dir, "profile/photo.jpg")
    private val _photo = MutableStateFlow<Bitmap?>(null)
    val photo: StateFlow<Bitmap?> = _photo

    /** Reads the saved photo, if there is one. Call once, off the main thread. */
    override suspend fun load() = withContext(Dispatchers.IO) {
        if (_photo.value == null && file.exists()) _photo.value = BitmapFactory.decodeFile(file.path)
    }

    /** Crops, shrinks and saves the image at [uri]; false when it couldn't be read as an image. */
    suspend fun setFrom(resolver: ContentResolver, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val decoded = runCatching { decodeSampled(resolver, uri, PROFILE_PHOTO_SIZE) }.getOrNull() ?: return@withContext false
        val upright = runCatching { resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees() } }.getOrNull() ?: 0
        save(squareCrop(decoded, PROFILE_PHOTO_SIZE, upright))
        true
    }

    /** The saved photo's file for the export, or null when there's none. */
    override fun savedFile(): File? = file.takeIf { it.exists() }

    /** Replaces the photo with one from an export; false when [bytes] isn't an image. */
    override suspend fun setFromBytes(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PROFILE_PHOTO_SIZE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@withContext false
        save(squareCrop(decoded, PROFILE_PHOTO_SIZE))
        true
    }

    private fun save(square: Bitmap) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
        _photo.value = square
    }

    fun remove() {
        file.delete()
        _photo.value = null
    }
}

/** Decodes at the smallest power-of-two scale that keeps the short side at least [minSide]. */
private fun decodeSampled(resolver: ContentResolver, uri: Uri, minSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    // A bounds-only decode always returns null; whether it read anything shows in outWidth/outHeight.
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= minSide) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}

private fun ExifInterface.rotationDegrees(): Int = when (getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
    ExifInterface.ORIENTATION_ROTATE_90 -> 90
    ExifInterface.ORIENTATION_ROTATE_180 -> 180
    ExifInterface.ORIENTATION_ROTATE_270 -> 270
    else -> 0
}

/** The largest centred square of [source], turned [rotation] degrees upright and scaled to [size] (never up). */
fun squareCrop(source: Bitmap, size: Int, rotation: Int = 0): Bitmap {
    val side = minOf(source.width, source.height)
    val x = (source.width - side) / 2
    val y = (source.height - side) / 2
    val out = minOf(size, side)
    val matrix = Matrix().apply {
        val s = out.toFloat() / side
        postScale(s, s)
        if (rotation != 0) postRotate(rotation.toFloat())
    }
    return Bitmap.createBitmap(source, x, y, side, side, matrix, true)
}
