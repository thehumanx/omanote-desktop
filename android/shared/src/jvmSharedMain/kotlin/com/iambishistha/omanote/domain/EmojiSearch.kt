package com.iambishistha.omanote.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class EmojiMatch(val emoji: String, val name: String)

/** Port of src/lib/emoji-search.ts over emojilib's table (assets/emoji/emoji-en-US.json), in its order. */
class EmojiIndex private constructor(private val entries: List<Entry>) {
    private class Entry(val emoji: String, val name: String, val keywords: List<String>)

    /** Exact keyword matches, then prefix, then substring; at most 8. Underscores also match as spaces. */
    /** An emoji's name in the table, if it's there (quickPickEmojiSuggestions). */
    fun nameOf(emoji: String): String? = entries.firstOrNull { it.emoji == emoji }?.name

    fun search(query: String, limit: Int = 8): List<EmojiMatch> {
        val q = query.lowercase().trim()
        if (q.isEmpty()) return emptyList()
        val exact = mutableListOf<Entry>()
        val starts = mutableListOf<Entry>()
        val contains = mutableListOf<Entry>()
        for (e in entries) {
            val spaced = e.keywords.map { it.replace('_', ' ') }
            when {
                e.keywords.any { it == q } || spaced.any { it == q } -> exact += e
                e.keywords.any { it.startsWith(q) } || spaced.any { it.startsWith(q) } -> starts += e
                e.keywords.any { it.contains(q) } || spaced.any { it.contains(q) } -> contains += e
            }
        }
        return (exact + starts + contains).take(limit).map { EmojiMatch(it.emoji, it.name) }
    }

    companion object {
        fun parse(json: String): EmojiIndex = EmojiIndex(
            Json.parseToJsonElement(json).jsonObject.map { (emoji, keywords) ->
                val list = keywords.jsonArray.map { it.jsonPrimitive.content }
                Entry(emoji, (list.firstOrNull() ?: "").replace('_', ' '), list)
            },
        )
    }
}
