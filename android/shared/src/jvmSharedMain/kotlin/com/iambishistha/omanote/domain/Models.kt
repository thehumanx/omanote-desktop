package com.iambishistha.omanote.domain

import kotlinx.serialization.Serializable

/**
 * The web's records (packages/shared/src/domain.ts) minus client-only fields. Room entities
 * map to and from these; field names match the export so nothing is renamed on import.
 * (Todo lives in Todo.kt.)
 */
@Serializable
data class TodoFolder(val id: String, val name: String, val icon: String? = null, val color: String? = null, val pinned: Boolean? = null, val createdAt: Long = 0, val updatedAt: Long = 0, val deletedAt: Long? = null)

@Serializable
data class NoteFolder(val id: String, val name: String, val icon: String? = null, val color: String? = null, val pinned: Boolean? = null, val createdAt: Long = 0, val updatedAt: Long = 0, val deletedAt: Long? = null)

@Serializable
data class Note(
    val id: String,
    val clientKey: String? = null,
    val title: String? = null,
    val body: String = "",
    val tags: List<String> = emptyList(),
    val folderId: String? = null,
    val folderName: String? = null,
    val deletedAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val createdDateKey: String = "",
)

@Serializable
data class Page(
    val id: String,
    val clientKey: String? = null,
    val title: String? = null,
    val icon: String? = null,
    val color: String? = null,
    val docJson: String = "",
    val preview: String = "",
    val hashtags: List<String>? = null,
    val pinned: Boolean? = null,
    val hidden: Boolean? = null,
    val deletedAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val createdDateKey: String = "",
    /** Last edit to the document itself (pin/hide don't move it). Not on the web's client; read as updatedAt when absent. */
    val editedAt: Long? = null,
)

@Serializable
data class BookmarkCategory(val id: String, val name: String, val icon: String? = null, val color: String? = null, val pinned: Boolean? = null, val createdAt: Long = 0, val updatedAt: Long? = null, val deletedAt: Long? = null)

@Serializable
data class Bookmark(
    val id: String,
    val clientKey: String? = null,
    val categoryId: String = "",
    val url: String = "",
    val title: String = "",
    val siteName: String? = null,
    val description: String? = null,
    val thumbnailUrl: String? = null,
    val faviconUrl: String? = null,
    val deletedAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long? = null,
    val createdDateKey: String = "",
    val pageId: String? = null,
)

@Serializable
data class EventEntry(
    val id: String,
    val clientKey: String? = null,
    val label: String = "",
    val loggedAt: Long = 0,
    val notes: String? = null,
    val sourceType: String? = null,
    val sourceTodoId: String? = null,
    val deletedAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long? = null,
    val createdDateKey: String = "",
)

/**
 * One file sent from [fromDevice] to [toDevice] (device ids); files sent together share [sendId].
 * The file itself is never kept: this is its card. [state]: open, delivered or cancelled.
 */
@Serializable
data class SentFile(
    val id: String,
    val sendId: String,
    val name: String,
    val mimeType: String,
    /** Null when the app it came from didn't say. */
    val size: Long?,
    val fromDevice: String,
    val toDevice: String,
    val state: String = OPEN,
    val createdAt: Long = 0,
    val createdDateKey: String = "",
    val updatedAt: Long = 0,
    val deletedAt: Long? = null,
) {
    companion object {
        const val OPEN = "open"
        const val DELIVERED = "delivered"
        const val CANCELLED = "cancelled"
    }
}

@Serializable
data class HistoryItem(
    val id: String,
    val module: String,
    val action: String,
    val itemId: String,
    val itemTitle: String = "",
    val diff: String? = null,
    val restorable: Boolean = false,
    val timestamp: Long = 0,
)
