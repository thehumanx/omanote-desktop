package com.iambishistha.omanote.domain

/** A `#tag` or `:shortcode` being typed: where its trigger character is, and what follows it up to the caret. */
data class ActiveToken(val start: Int, val partial: String)

private val WHITESPACE = Regex("\\s")
private val HASHTAG_PARTIAL = Regex("^[a-zA-Z]\\w*$")
private val SHORTCODE_PARTIAL = Regex("^[a-zA-Z0-9_+-]*$")

private fun findTrigger(text: String, cursor: Int, trigger: Char, partialOk: (String) -> Boolean): ActiveToken? {
    val before = text.substring(0, cursor.coerceIn(0, text.length))
    val index = before.lastIndexOf(trigger)
    if (index == -1) return null
    if (index > 0 && !WHITESPACE.matches(before[index - 1].toString())) return null
    val partial = before.substring(index + 1)
    if (partial.isNotEmpty() && !partialOk(partial)) return null
    return ActiveToken(index, partial)
}

/** src/lib/hashtags.ts findActiveHashtag: a `#` at the start or after whitespace, then a letter and word characters. */
fun findActiveHashtag(text: String, cursor: Int): ActiveToken? = findTrigger(text, cursor, '#') { HASHTAG_PARTIAL.matches(it) }

/** src/lib/emoji-trigger.ts: a `:` at the start or after whitespace, then shortcode characters. */
fun findActiveEmojiTrigger(text: String, cursor: Int): ActiveToken? = findTrigger(text, cursor, ':') { SHORTCODE_PARTIAL.matches(it) }

/** The pickers' selectSuggestion: swap the token for [insert] plus a space; returns the text and the caret after the space. */
fun replaceToken(text: String, token: ActiveToken, insert: String): Pair<String, Int> {
    val before = text.substring(0, token.start)
    val after = text.substring(token.start + 1 + token.partial.length)
    return "$before$insert $after" to before.length + insert.length + 1
}

/**
 * listUserHashtags as the pickers call it (limit 8): with a prefix, matching tags in name order;
 * without one, newest first (a tag is created when it's first used).
 */
fun hashtagSuggestions(prefix: String, usages: List<HashtagUsage>, limit: Int = 8): List<String> {
    val firstUse = usages.groupBy { it.hashtagName }.mapValues { (_, list) -> list.minOf { it.createdAt } }
    val p = prefix.trim().lowercase()
    return if (p.isNotEmpty()) firstUse.keys.filter { it.startsWith(p) }.sorted().take(limit)
    else firstUse.entries.sortedByDescending { it.value }.map { it.key }.take(limit)
}
