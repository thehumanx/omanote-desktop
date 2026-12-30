package com.iambishistha.omanote.data.io

import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

/**
 * The web's export format v2 (`data.json`, src/lib/export-v2.ts). The record types are the
 * domain models, whose field names already match the web's.
 */
@Serializable
data class ExportImage(val key: String, val file: String, val mimeType: String, val bytes: Long)

@Serializable
data class ExportImageError(val key: String, val reason: String)

const val EXPORT_WARNING = "This file contains unencrypted data. Store it securely."

@Serializable
data class ExportV2Data(
    val version: Int = 2,
    val app: String = "omanote",
    val exportedAt: String? = null,
    val warning: String? = EXPORT_WARNING,
    val todos: List<Todo>? = null,
    val todoFolders: List<TodoFolder>? = null,
    val notes: List<Note>? = null,
    val noteFolders: List<NoteFolder>? = null,
    val pages: List<Page>? = null,
    val bookmarks: List<Bookmark>? = null,
    val bookmarkCategories: List<BookmarkCategory>? = null,
    val events: List<EventEntry>? = null,
    val history: List<HistoryItem>? = null,
    /** Files sent between devices: what and when. The files themselves aren't in the export, and an import skips the list. */
    val files: List<ExportFile>? = null,
    /** The links that open a page in a browser, with what it takes to change and stop them: without these, nobody could after moving to a new device. */
    val shares: List<com.iambishistha.omanote.domain.share.PageShare>? = null,
    val rssSubscriptions: JsonArray? = null,
    val images: List<ExportImage>? = null,
    val imageErrors: List<ExportImageError>? = null,
    /** The Android app's settings (theme, scene, name, reminders): the web ignores it. */
    val appSettings: ExportSettings? = null,
    /** The zip entry holding the Android profile photo (the web has none and ignores it). */
    val profilePhoto: String? = null,
)

@Serializable
data class ExportFile(val name: String, val size: Long? = null, val createdAt: Long = 0)

/** Settings carried by an Android export, so moving phones keeps the look and the name. Absent fields stay as they are. */
@Serializable
data class ExportSettings(
    val themeMode: String? = null,
    val displayName: String? = null,
    val fontFamily: String? = null,
    val backgroundScene: String? = null,
    val sceneGrain: String? = null,
    val texture: String? = null,
    val completeTodoOnRowClick: Boolean? = null,
    val openLinksInApp: Boolean? = null,
    val edgeBlur: Boolean? = null,
    val reminderLeadMinutes: Int? = null,
    val defaultSnoozeMinutes: Int? = null,
    val linkStyle: String? = null,
    val showFolderTitles: Boolean? = null,
) {
    /** [current] with these values laid over it, each only if it's one the app knows. */
    fun applyTo(current: com.iambishistha.omanote.domain.UserSettings) = current.copy(
        themeMode = themeMode?.takeIf { it in com.iambishistha.omanote.domain.THEME_MODES } ?: current.themeMode,
        displayName = displayName?.take(com.iambishistha.omanote.domain.MAX_NAME_LENGTH) ?: current.displayName,
        fontFamily = fontFamily?.takeIf { it in com.iambishistha.omanote.domain.FONT_FAMILIES } ?: current.fontFamily,
        backgroundScene = backgroundScene?.takeIf { it in com.iambishistha.omanote.domain.BACKGROUND_SCENES } ?: current.backgroundScene,
        sceneGrain = sceneGrain?.takeIf { it in com.iambishistha.omanote.domain.SCENE_GRAINS } ?: current.sceneGrain,
        texture = texture?.takeIf { it in com.iambishistha.omanote.domain.TEXTURES } ?: current.texture,
        completeTodoOnRowClick = completeTodoOnRowClick ?: current.completeTodoOnRowClick,
        openLinksInApp = openLinksInApp ?: current.openLinksInApp,
        edgeBlur = edgeBlur ?: current.edgeBlur,
        reminderLeadMinutes = reminderLeadMinutes?.takeIf { it in com.iambishistha.omanote.domain.REMINDER_LEAD_MINUTES } ?: current.reminderLeadMinutes,
        defaultSnoozeMinutes = defaultSnoozeMinutes?.takeIf { it in com.iambishistha.omanote.domain.DEFAULT_SNOOZE_MINUTES } ?: current.defaultSnoozeMinutes,
        linkStyle = linkStyle?.takeIf { it in com.iambishistha.omanote.domain.LINK_STYLES } ?: current.linkStyle,
        showFolderTitles = showFolderTitles ?: current.showFolderTitles,
    )

    companion object {
        fun of(s: com.iambishistha.omanote.domain.UserSettings) = ExportSettings(
            s.themeMode, s.displayName, s.fontFamily, s.backgroundScene, s.sceneGrain, s.texture,
            s.completeTodoOnRowClick, s.openLinksInApp, s.edgeBlur, s.reminderLeadMinutes, s.defaultSnoozeMinutes, s.linkStyle,
            s.showFolderTitles,
        )
    }
}

/** The older v1 export: no ids, folders by name. */
@Serializable
internal data class V1Data(
    val todos: List<V1Todo>? = null,
    val notes: List<V1Note>? = null,
    val pages: List<V1Page>? = null,
    val bookmarks: List<V1Bookmark>? = null,
    val events: List<V1Event>? = null,
)

@Serializable
internal data class V1Todo(
    val title: String = "", val notes: String? = null, val folderName: String? = null, val folderIcon: String? = null,
    val dueDateKey: String? = null, val dueTime: String? = null, val priority: String = "normal", val status: String = "open",
    val createdDateKey: String = "", val createdAt: Long = 0, val recurrence: com.iambishistha.omanote.domain.RecurrenceRule? = null,
    val reminderEveryMinutes: Int? = null, val reminderUntil: Long? = null,
)

@Serializable
internal data class V1Note(val title: String? = null, val body: String = "", val tags: List<String> = emptyList(), val folderName: String? = null, val folderIcon: String? = null, val createdDateKey: String = "", val createdAt: Long = 0)

@Serializable
internal data class V1Page(val title: String? = null, val docJson: String = "", val preview: String = "", val hashtags: List<String>? = null, val createdDateKey: String = "", val createdAt: Long = 0)

@Serializable
internal data class V1Bookmark(
    val url: String = "", val title: String = "", val siteName: String? = null, val description: String? = null, val thumbnailUrl: String? = null,
    val faviconUrl: String? = null, val categoryName: String? = null, val categoryIcon: String? = null, val createdDateKey: String = "", val createdAt: Long = 0,
)

@Serializable
internal data class V1Event(val label: String = "", val notes: String? = null, val loggedAt: Long = 0, val createdDateKey: String = "", val createdAt: Long = 0)

val ExportJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
