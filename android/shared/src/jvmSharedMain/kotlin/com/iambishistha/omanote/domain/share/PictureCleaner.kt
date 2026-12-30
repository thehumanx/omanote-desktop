package com.iambishistha.omanote.domain.share

import java.io.ByteArrayOutputStream

/** A picture ready to share: [bytes] as they were taken, without what the camera wrote beside them. */
class CleanPicture(val bytes: ByteArray, val type: String, val width: Int, val height: Int)

/**
 * [bytes] without location, camera details, comments, embedded thumbnails or anything after the picture's
 * end (a phone may put a whole video there). The picture itself isn't touched, and a photo's rotation stays.
 * Null for a kind it can't take apart: draw it again as a JPEG instead of sending it as it is.
 */
fun cleanPicture(bytes: ByteArray): CleanPicture? = try {
    when {
        bytes.starts(0xFF, 0xD8) -> cleanJpeg(bytes)
        bytes.starts(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> cleanPng(bytes)
        bytes.text(0, 4) == "RIFF" && bytes.text(8, 4) == "WEBP" -> cleanWebp(bytes)
        bytes.text(0, 6) in setOf("GIF87a", "GIF89a") -> cleanGif(bytes)
        else -> null
    }
} catch (_: IndexOutOfBoundsException) {
    null // Cut short or not what it says it is.
}

private fun ByteArray.starts(vararg start: Int) = size >= start.size && start.indices.all { u8(it) == start[it] }
private fun ByteArray.u8(at: Int) = this[at].toInt() and 0xFF
private fun ByteArray.u16(at: Int) = u8(at) shl 8 or u8(at + 1)
private fun ByteArray.u32(at: Int) = u16(at) shl 16 or u16(at + 2)
private fun ByteArray.le16(at: Int) = u8(at) or (u8(at + 1) shl 8)
private fun ByteArray.le24(at: Int) = le16(at) or (u8(at + 2) shl 16)
private fun ByteArray.le32(at: Int) = le24(at) or (u8(at + 3) shl 24)
private fun ByteArray.text(at: Int, length: Int) = if (at + length > size) "" else String(this, at, length, Charsets.ISO_8859_1)
/** Copies [length] bytes, or fails as reading past the end does. */
private fun ByteArrayOutputStream.take(from: ByteArray, at: Int, length: Int) {
    if (at < 0 || length < 0 || length > from.size - at) throw IndexOutOfBoundsException()
    write(from, at, length)
}

private fun cleanJpeg(b: ByteArray): CleanPicture? {
    val body = ByteArrayOutputStream(b.size)
    var turned = 1
    var width = 0
    var height = 0
    var at = 2
    while (true) {
        if (b.u8(at) != 0xFF) return null
        val marker = b.u8(at + 1)
        when (marker) {
            0xFF -> { at++; continue } // Padding before a marker.
            0xD9 -> break
            0x01, in 0xD0..0xD7 -> { at += 2; continue }
        }
        val length = b.u16(at + 2)
        if (length < 2) return null
        val data = at + 4
        if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) { height = b.u16(data + 1); width = b.u16(data + 3) }
        if (marker == 0xE1 && b.text(data, 6) == "Exif\u0000\u0000") turned = rotation(b, data + 6, at + 2 + length)
        val keep = when (marker) {
            0xE0, 0xEE -> true // JFIF, and Adobe's note on how the colours are stored.
            0xE2 -> b.text(data, 11) == "ICC_PROFILE"
            0xFE, in 0xE1..0xEF -> false
            else -> true
        }
        if (keep) body.take(b, at, 2 + length)
        at += 2 + length
        if (marker == 0xDA) {
            // The picture's own data runs to the next real marker.
            val start = at
            while (!(b.u8(at) == 0xFF && b.u8(at + 1).let { it != 0 && it != 0xFF && it !in 0xD0..0xD7 })) at++
            body.take(b, start, at - start)
        }
    }
    if (width == 0 || height == 0) return null
    val out = ByteArrayOutputStream(body.size() + 40)
    out.write(byteArrayOf(-1, 0xD8.toByte()))
    if (turned != 1) out.write(rotationOnly(turned))
    body.writeTo(out)
    out.write(byteArrayOf(-1, 0xD9.toByte()))
    return if (turned >= 5) CleanPicture(out.toByteArray(), "image/jpeg", height, width) else CleanPicture(out.toByteArray(), "image/jpeg", width, height)
}

/** The Orientation tag (1 to 8) of the Exif block between [tiff] and [end]; 1 when it has none. */
private fun rotation(b: ByteArray, tiff: Int, end: Int): Int = try {
    val little = b.text(tiff, 2) == "II"
    fun two(at: Int) = if (little) b.le16(at) else b.u16(at)
    fun four(at: Int) = if (little) b.le32(at) else b.u32(at)
    val list = tiff + four(tiff + 4)
    if (list !in tiff until end) 1
    else (0 until two(list)).map { list + 2 + it * 12 }.firstOrNull { it + 12 <= end && two(it) == 0x0112 }?.let { two(it + 8) }?.takeIf { it in 1..8 } ?: 1
} catch (_: IndexOutOfBoundsException) {
    1
}

/** An Exif block that says how the photo is turned and nothing else. */
private fun rotationOnly(turned: Int): ByteArray {
    val tiff = byteArrayOf(0x4D, 0x4D, 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, turned.toByte(), 0, 0, 0, 0, 0, 0)
    val exif = "Exif\u0000\u0000".toByteArray() + tiff
    return byteArrayOf(-1, 0xE1.toByte(), 0, (exif.size + 2).toByte()) + exif
}

/** What draws a PNG, still or moving. Text, times and Exif aren't on the list. */
private val PNG_PARTS = setOf("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "cICP", "sBIT", "bKGD", "pHYs", "acTL", "fcTL", "fdAT")

private fun cleanPng(b: ByteArray): CleanPicture? {
    if (b.text(12, 4) != "IHDR") return null
    val out = ByteArrayOutputStream(b.size)
    out.take(b, 0, 8)
    var at = 8
    while (true) {
        val length = b.u32(at)
        if (length < 0) return null
        val name = b.text(at + 4, 4)
        if (name in PNG_PARTS) out.take(b, at, length + 12)
        if (name == "IEND") break
        at += length + 12
    }
    return CleanPicture(out.toByteArray(), "image/png", b.u32(16), b.u32(20))
}

private fun cleanWebp(b: ByteArray): CleanPicture? {
    val body = ByteArrayOutputStream(b.size)
    val end = minOf(b.size.toLong(), 8L + (b.le32(4).toLong() and 0xFFFFFFFFL)).toInt()
    var width = 0
    var height = 0
    var at = 12
    while (at + 8 <= end) {
        val name = b.text(at, 4)
        val length = b.le32(at + 4)
        if (length < 0) return null
        val data = at + 8
        val padded = minOf(length + (length and 1), b.size - data)
        when (name) {
            "EXIF", "XMP " -> Unit
            "VP8X" -> {
                width = b.le24(data + 4) + 1
                height = b.le24(data + 7) + 1
                body.take(b, at, 8)
                body.write(b.u8(data) and 0x0C.inv()) // It no longer has Exif or XMP.
                body.take(b, data + 1, padded - 1)
            }
            else -> {
                if (width == 0 && name == "VP8 ") { width = b.le16(data + 6) and 0x3FFF; height = b.le16(data + 8) and 0x3FFF }
                if (width == 0 && name == "VP8L") b.le32(data + 1).let { width = (it and 0x3FFF) + 1; height = (it shr 14 and 0x3FFF) + 1 }
                if (name in setOf("VP8 ", "VP8L", "ALPH", "ANIM", "ANMF", "ICCP")) body.take(b, at, 8 + padded)
            }
        }
        at = data + padded
    }
    if (width == 0 || height == 0) return null
    val size = body.size() + 4
    val head = "RIFF".toByteArray() + byteArrayOf(size.toByte(), (size shr 8).toByte(), (size shr 16).toByte(), (size shr 24).toByte()) + "WEBP".toByteArray()
    return CleanPicture(head + body.toByteArray(), "image/webp", width, height)
}

private fun cleanGif(b: ByteArray): CleanPicture? {
    val out = ByteArrayOutputStream(b.size)
    fun table(flags: Int) = if (flags and 0x80 != 0) 3 shl ((flags and 7) + 1) else 0
    /** Past the run of sized blocks at [from], and the empty one that ends it. */
    fun past(from: Int): Int { var i = from; while (b.u8(i) != 0) i += b.u8(i) + 1; return i + 1 }
    var at = 13 + table(b.u8(10))
    out.take(b, 0, at)
    while (true) {
        val end = when (b.u8(at)) {
            0x3B -> break
            0x2C -> past(at + 10 + table(b.u8(at + 9)) + 1)
            0x21 -> past(at + 2)
            else -> return null
        }
        val comment = b.u8(at) == 0x21 && b.u8(at + 1) == 0xFE
        // An "application" block is how often it loops, or an editor's notes.
        val notes = b.u8(at) == 0x21 && b.u8(at + 1) == 0xFF && b.text(at + 3, 11) !in setOf("NETSCAPE2.0", "ANIMEXTS1.0")
        if (!comment && !notes) out.take(b, at, end - at)
        at = end
    }
    out.write(0x3B)
    return CleanPicture(out.toByteArray(), "image/gif", b.le16(6), b.le16(8))
}
