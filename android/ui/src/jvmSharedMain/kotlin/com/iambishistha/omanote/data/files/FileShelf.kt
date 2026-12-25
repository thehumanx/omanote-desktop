package com.iambishistha.omanote.data.files

import com.iambishistha.omanote.data.transfer.FilePlaceEntity
import java.io.File

/** What a card can do with a file on this device. A location is what `file_places` keeps: a path, or a content address on Android. */
interface FileShelf {
    suspend fun exists(location: String): Boolean

    /** Whether what's at [place] is still as it was when it arrived. */
    suspend fun unchanged(place: FilePlaceEntity): Boolean

    /** Opens it with the app the system uses. False when there's none. */
    suspend fun open(location: String, mimeType: String): Boolean

    /** False when it wasn't allowed. */
    suspend fun delete(location: String): Boolean

    /** The computer's file manager, with the file selected. */
    fun showInFolder(location: String) {}

    /** Moves the file into [folder] (the computer only) and remembers it there. */
    suspend fun moveTo(fileId: String, folder: File): Boolean = false
}
