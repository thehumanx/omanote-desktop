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

    private companion object { const val KEY = "composer.draft" }
}
