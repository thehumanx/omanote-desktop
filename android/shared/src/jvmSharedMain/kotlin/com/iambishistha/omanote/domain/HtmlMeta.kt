package com.iambishistha.omanote.domain

/** Port of workers/shared/html-meta.ts: meta tags, entities, favicon choice, URL resolution. */

fun decodeHtmlEntities(value: String): String = value
    .replace(Regex("&#x([0-9a-f]+);", RegexOption.IGNORE_CASE)) { m -> m.groupValues[1].toIntOrNull(16)?.takeIf { it <= 0x10FFFF }?.let { String(Character.toChars(it)) } ?: m.value }
    .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.takeIf { it <= 0x10FFFF }?.let { String(Character.toChars(it)) } ?: m.value }
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&apos;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&nbsp;", " ")

fun extractMeta(html: String, key: String): String? {
    val k = Regex.escape(key)
    val patterns = listOf(
        "<meta[^>]+property=[\"']$k[\"'][^>]+content=[\"']([^\"']+)[\"'][^>]*>",
        "<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']$k[\"'][^>]*>",
        "<meta[^>]+name=[\"']$k[\"'][^>]+content=[\"']([^\"']+)[\"'][^>]*>",
        "<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+name=[\"']$k[\"'][^>]*>",
    )
    for (p in patterns) {
        val v = Regex(p, RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
        if (!v.isNullOrEmpty()) return decodeHtmlEntities(v.trim())
    }
    return null
}

fun extractAttribute(tag: String, name: String): String? {
    Regex("$name=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)?.let { if (it.isNotEmpty()) return decodeHtmlEntities(it.trim()) }
    return Regex("$name=([^\\s\"'>/][^\\s>]*)", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }?.let { decodeHtmlEntities(it.trim()) }
}

fun extractLinkTags(html: String): List<String> = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).map { it.value }.toList()

private fun parseIconSizes(value: String?): Int {
    if (value == null) return 0
    var best = 0
    for (token in value.split(Regex("\\s+"))) {
        val m = Regex("^(\\d+)[xX](\\d+)$").find(token) ?: continue
        val w = m.groupValues[1].toIntOrNull() ?: continue
        val h = m.groupValues[2].toIntOrNull() ?: continue
        best = maxOf(best, minOf(w, h))
    }
    return best
}

private fun scoreFaviconCandidate(tag: String): Int? {
    val rel = extractAttribute(tag, "rel")?.lowercase() ?: ""
    val type = extractAttribute(tag, "type")?.lowercase() ?: ""
    val href = extractAttribute(tag, "href") ?: ""
    val sizes = parseIconSizes(extractAttribute(tag, "sizes"))
    if (href.isEmpty()) return null
    if (!("icon" in rel || "apple-touch-icon" in rel || "shortcut" in rel)) return null
    var score = 0
    if ("apple-touch-icon" in rel) score += 25
    if ("icon" in rel) score += 20
    if ("shortcut" in rel) score += 5
    score += when {
        "svg" in type -> 60
        "png" in type -> 35
        "webp" in type -> 30
        "jpeg" in type || "jpg" in type -> 20
        "x-icon" in type || "icon" in type -> 10
        else -> 0
    }
    score += when {
        sizes >= 64 -> 40
        sizes >= 32 -> 30
        sizes >= 24 -> 15
        sizes > 0 -> 5
        else -> 0
    }
    score += when {
        href.endsWith(".svg") -> 25
        href.endsWith(".png") -> 15
        href.endsWith(".webp") -> 10
        href.endsWith(".ico") -> 2
        else -> 0
    }
    if ("logo" in href) score += 10
    if ("icon" in href) score += 5
    return score
}

fun chooseBestFaviconUrl(html: String, baseUrl: String): String? {
    val best = extractLinkTags(html)
        .mapNotNull { tag -> extractAttribute(tag, "href")?.let { href -> scoreFaviconCandidate(tag)?.let { href to it } } }
        .sortedByDescending { it.second }
        .firstOrNull()?.first
    if (best != null) return resolveUrlOrNull(baseUrl, best) ?: best
    return resolveUrlOrNull(baseUrl, "/favicon.ico")
}

/** `new URL(maybeRelative, base).toString()`, or null where that throws. */
fun resolveUrlOrNull(base: String, maybeRelative: String): String? {
    WhatwgUrl.parse(maybeRelative)?.let { return it.serialize() }
    if (Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:").containsMatchIn(maybeRelative) && !maybeRelative.startsWith("//")) {
        // An absolute URL with a scheme the parser doesn't model (data:, javascript:): kept as is.
        return maybeRelative
    }
    val normalizedBase = WhatwgUrl.parse(base)?.serialize() ?: return null
    return runCatching { java.net.URI(normalizedBase).resolve(java.net.URI(maybeRelative.replace(" ", "%20"))).toString() }.getOrNull()
        ?.let { WhatwgUrl.parse(it)?.serialize() ?: it }
}

fun resolveUrl(base: String, maybeRelative: String?): String? {
    if (maybeRelative.isNullOrEmpty()) return null
    return resolveUrlOrNull(base, maybeRelative) ?: maybeRelative
}

fun prettyHostname(url: String): String = (WhatwgUrl.parse(url)?.host ?: url).removePrefix("www.")
