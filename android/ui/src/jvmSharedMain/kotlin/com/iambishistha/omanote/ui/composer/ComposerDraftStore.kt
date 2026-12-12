package com.iambishistha.omanote.ui.composer

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** What the composer held when it closed: enough to put every mode back as it was. */
data class ComposerDraft(
    val mode: DraftMode,
    val todoLines: List<String>,
    val noteMarkdown: String,
    val eventLines: List<String>,
    val bookmarkUrl: String,
)

/**
 * Where each kind last went and the folders picked lately, newest first. Kept apart from the
 * draft, which is cleared on every save, so "last used" outlives both the save and the process.
 */
data class ComposerFolders(
    val last: Map<DraftMode, String>,
    val recent: Map<DraftMode, List<String>>,
)

/**
 * The composer's draft in app-private storage, so it survives closing the composer and Android
 * killing the app. Plain text, like the rest of the Android app's storage today (spec §4).
 */
class ComposerDraftStore(private val prefs: SharedPreferences) {
    fun write(draft: ComposerDraft) {
        val json = JSONObject()
            .put("mode", draft.mode.name)
            .put("todoLines", JSONArray(draft.todoLines))
            .put("note", draft.noteMarkdown)
            .put("eventLines", JSONArray(draft.eventLines))
            .put("bookmarkUrl", draft.bookmarkUrl)
        prefs.edit().putString(KEY, json.toString()).apply()
    }

    fun read(): ComposerDraft? = prefs.getString(KEY, null)?.let { raw ->
        runCatching {
            val o = JSONObject(raw)
            fun strings(name: String) = o.optJSONArray(name)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()
            ComposerDraft(
                mode = runCatching { DraftMode.valueOf(o.getString("mode")) }.getOrDefault(DraftMode.NOTE),
                todoLines = strings("todoLines"),
                noteMarkdown = o.optString("note"),
                eventLines = strings("eventLines"),
                bookmarkUrl = o.optString("bookmarkUrl"),
            )
        }.getOrNull()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    /** Written with `commit()`: a few bytes, and it must be on disk before the app can be swiped away. */
    fun writeFolders(folders: ComposerFolders) {
        val last = JSONObject()
        for ((mode, name) in folders.last) last.put(mode.name, name)
        val recent = JSONObject()
        for ((mode, names) in folders.recent) recent.put(mode.name, JSONArray(names))
        prefs.edit().putString(FOLDERS_KEY, JSONObject().put("last", last).put("recent", recent).toString()).commit()
    }

    fun readFolders(): ComposerFolders? = prefs.getString(FOLDERS_KEY, null)?.let { raw ->
        runCatching {
            val o = JSONObject(raw)
            val last = o.optJSONObject("last")
            val recent = o.optJSONObject("recent")
            ComposerFolders(
                last = DraftMode.entries.mapNotNull { m -> last?.takeIf { it.has(m.name) }?.let { m to it.getString(m.name) } }.toMap(),
                recent = DraftMode.entries.mapNotNull { m -> recent?.optJSONArray(m.name)?.let { a -> m to List(a.length()) { a.getString(it) } } }.toMap(),
            )
        }.getOrNull()
    }

    private companion object {
        const val KEY = "composer.draft"
        const val FOLDERS_KEY = "composer.folders"
    }
}
