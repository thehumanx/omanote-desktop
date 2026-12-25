package com.iambishistha.omanote.data.transfer

import com.iambishistha.omanote.domain.SentFile
import java.io.InputStream
import java.io.OutputStream

/** What a file is like right now. [size] and [modifiedAt] are null where the platform doesn't say. */
data class FileStat(val name: String, val mimeType: String, val size: Long?, val modifiedAt: Long?)

/** Reading files where they are (spec 2026-12-24-file-sending: omanote never keeps a copy). */
interface FileAccess {
    /** Null when the file can't be read any more: moved, deleted, or access was taken back. */
    suspend fun stat(location: String): FileStat?

    /** The file's bytes from [from] on. */
    suspend fun open(location: String, from: Long): InputStream
}

/** Where received files are written: a hidden or marked part first, its real name only once it's whole. */
interface FileInbox {
    /** False when the folder is missing (a drive that isn't plugged in). */
    suspend fun ready(): Boolean
    suspend fun freeBytes(): Long

    /** How much of [file] is already here from before; 0 when none. */
    suspend fun partSize(file: SentFile): Long

    /** Adds to the part after [from] bytes; 0 starts it empty. */
    suspend fun openPart(file: SentFile, from: Long): OutputStream

    /** Gives the whole part its real name, never over another file. Returns its location. */
    suspend fun finish(file: SentFile): String
    suspend fun discard(file: SentFile)
}
