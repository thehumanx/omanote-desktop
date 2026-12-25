package com.iambishistha.omanote.system.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.iambishistha.omanote.data.files.FileShelf
import com.iambishistha.omanote.data.transfer.FilePlaceEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Files on the phone: a content address, or on Android 8 and 9 the path of one in Downloads/omanote. */
class AndroidFileShelf(private val context: Context) : FileShelf {
    private fun plain(location: String): File? = location.takeIf { it.startsWith("/") }?.let(::File)

    override suspend fun exists(location: String): Boolean = withContext(Dispatchers.IO) {
        plain(location)?.isFile ?: (AndroidFileAccess(context).stat(location) != null)
    }

    override suspend fun unchanged(place: FilePlaceEntity): Boolean = withContext(Dispatchers.IO) {
        val now = plain(place.location)?.takeIf { it.isFile }?.let { it.length() to it.lastModified() }
            ?: AndroidFileAccess(context).stat(place.location)?.let { it.size to it.modifiedAt } ?: return@withContext false
        // Downloads doesn't always say when, but an address there is only ever one file's.
        now.first == place.size && (now.second == null || place.modifiedAt == null || now.second == place.modifiedAt)
    }

    override suspend fun open(location: String, mimeType: String): Boolean = withContext(Dispatchers.Main) {
        val uri = plain(location)?.let { FileProvider.getUriForFile(context, "${context.packageName}.files", it) } ?: Uri.parse(location)
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    override suspend fun delete(location: String): Boolean = withContext(Dispatchers.IO) {
        // After a reinstall Android no longer counts the file as omanote's, and refuses.
        plain(location)?.delete() ?: runCatching { context.contentResolver.delete(Uri.parse(location), null, null) > 0 }.getOrDefault(false)
    }
}
