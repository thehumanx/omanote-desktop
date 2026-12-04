package com.iambishistha.omanote.domain

import kotlin.math.abs

/** Port of src/lib/hashtags.ts. Colours are the web's SVG values (light and dark). */
data class HashtagColor(val lightBg: Long, val lightText: String, val darkBg: Long, val darkText: String)

val HASHTAG_COLORS = listOf(
    HashtagColor(0xFFEDE9FE, "#6d28d9", 0xFF221043, "#c4b5fd"),
    HashtagColor(0xFFE0F2FE, "#0369a1", 0xFF0B2233, "#7dd3fc"),
    HashtagColor(0xFFD1FAE5, "#047857", 0xFF07201B, "#6ee7b7"),
    HashtagColor(0xFFFEF3C7, "#b45309", 0xFF2F1609, "#fcd34d"),
    HashtagColor(0xFFFFE4E6, "#be123c", 0xFF340916, "#fda4af"),
    HashtagColor(0xFFE0E7FF, "#4338ca", 0xFF181634, "#a5b4fc"),
    HashtagColor(0xFFCCFBF1, "#0f766e", 0xFF082222, "#5eead4"),
    HashtagColor(0xFFFFEDD5, "#c2410c", 0xFF2E120B, "#fdba74"),
    HashtagColor(0xFFFCE7F3, "#be185d", 0xFF360A1C, "#f9a8d4"),
    HashtagColor(0xFFECFCCB, "#4d7c0f", 0xFF16220A, "#bef264"),
)

/** The web's simpleHash: 32-bit `(h << 5) - h + charCode`, then Math.abs (which can't overflow in JS). */
fun hashtagColorIndex(name: String): Int {
    var hash = 0
    for (ch in name.lowercase()) hash = (hash shl 5) - hash + ch.code
    return (abs(hash.toLong()) % HASHTAG_COLORS.size).toInt()
}

fun hashtagColor(name: String): HashtagColor = HASHTAG_COLORS[hashtagColorIndex(name)]

private val HASHTAG = Regex("(?:^|\\s)#([a-zA-Z]\\w*)")

/** Unique lowercase hashtag names, first-seen order. */
fun parseHashtags(text: String): List<String> = HASHTAG.findAll(text).map { it.groupValues[1].lowercase() }.distinct().toList()

data class HashtagSegment(val text: String, val isHashtag: Boolean, val name: String?)

private val HIGHLIGHT = Regex("((?:^|\\s)#[a-zA-Z]\\w*)")

/** JavaScript's `text.split(/(…)/)`: pieces between matches, with the matches kept. */
fun hashtagHighlightSegments(text: String): List<HashtagSegment> {
    val parts = mutableListOf<String>()
    var last = 0
    for (m in HIGHLIGHT.findAll(text)) {
        parts += text.substring(last, m.range.first)
        parts += m.value
        last = m.range.last + 1
    }
    parts += text.substring(last)
    return parts.map { part ->
        val trimmed = part.trim()
        if (trimmed.startsWith("#") && trimmed.length > 1) HashtagSegment(part, true, trimmed.substring(1)) else HashtagSegment(part, false, null)
    }
}

