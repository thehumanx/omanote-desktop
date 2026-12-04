package com.iambishistha.omanote.domain

/** Ports of the note parts of src/lib/folder-keys.ts and src/lib/folder-stats.ts, and of src/lib/attachment-link-preview.ts. */

fun noteFolderDisplayName(note: Note, folderNameById: Map<String, String>): String {
    note.folderId?.let { id -> folderNameById[id]?.let { return it } }
    return note.folderName?.trim()?.takeIf { it.isNotEmpty() } ?: UNCATEGORIZED_FOLDER_LABEL
}

/** The note's folder key: its display name, normalised (makeNoteFolderKey). */
fun makeNoteFolderKey(folderNameById: Map<String, String>): (Note) -> String = { note -> normalizeNoteFolderName(noteFolderDisplayName(note, folderNameById)) }

fun notePreviewOrder(items: List<Note>): List<Note> = items.sortedByDescending { it.updatedAt }

private val HEADING = Regex("^[$JS_SPACE]{0,3}#{1,6}[$JS_SPACE]+")
private val LIST_MARKER = Regex("^[$JS_SPACE]*(?:[-*+]|\\d+\\.)[$JS_SPACE]+(?:\\[[ xX]\\][$JS_SPACE]+)?")
private val QUOTE = Regex("^[$JS_SPACE]*>[$JS_SPACE]?")
private val LINK = Regex("!?\\[([^\\]]*)\\]\\([^)]*\\)")
private val EMPHASIS = Regex("[*_~`]+")

/** A note's title, or its first non-empty body line with markdown removed (noteFirstLine). */
fun noteFirstLine(note: Note): String {
    note.title?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    for (raw in note.body.split("\n")) {
        val line = raw.replace(HEADING, "").replace(LIST_MARKER, "").replace(QUOTE, "").replace(LINK, "$1").replace(EMPHASIS, "").trim()
        if (line.isNotEmpty()) return line
    }
    return ""
}

private val LINK_TOKEN = Regex("\\[[^\\]]+\\]\\(([^)]+)\\)|(https?://[^$JS_SPACE<]+|(?:www\\.)?[a-z0-9.-]+\\.[a-z]{2,}(?:/[^$JS_SPACE<]*)?)", RegexOption.IGNORE_CASE)

private fun stripLinkPunctuation(value: String): String {
    var next = value.trim()
    while (next.isNotEmpty() && next[0] in "([<\"'") next = next.substring(1).trimStart()
    while (next.isNotEmpty() && next.last() in ".,!?;:'\"") next = next.dropLast(1).trimEnd()
    while (next.endsWith(")") && next.count { it == ')' } > next.count { it == '(' }) next = next.dropLast(1).trimEnd()
    while (next.endsWith("]") && next.count { it == ']' } > next.count { it == '[' }) next = next.dropLast(1).trimEnd()
    while (next.endsWith(">")) next = next.dropLast(1).trimEnd()
    return next
}

private fun isPreviewAllowedHost(url: String): Boolean {
    val host = WhatwgUrl.parse(url)?.host?.removePrefix("[")?.removeSuffix("]")?.lowercase() ?: return false
    if (host.isEmpty()) return false
    if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) return false
    return !isPrivateIpLiteral(host)
}

private fun toPreviewableUrl(candidate: String): String? {
    val cleaned = stripLinkPunctuation(candidate).ifEmpty { return null }
    val normalized = normalizeLinkUrl(cleaned) ?: return null
    if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) return null
    return normalized.takeIf { isPreviewAllowedHost(it) }
}

/** Every distinct link a preview could be fetched for, in order (extractAllPreviewableUrls). */
fun extractAllPreviewableUrls(vararg values: String?): List<String> {
    val seen = LinkedHashSet<String>()
    for (value in values) {
        if (value.isNullOrEmpty()) continue
        for (m in LINK_TOKEN.findAll(value)) {
            val markdown = m.groups[1]?.value
            val bare = m.groups[2]?.value
            val candidate = markdown ?: bare ?: continue
            if (markdown == null && m.range.first > 0 && value[m.range.first - 1] == '@') continue
            toPreviewableUrl(candidate)?.let { seen += it }
        }
    }
    return seen.toList()
}

/** Port of packages/shared/src/ip-ranges.ts. Malformed input counts as private. */
fun isPrivateIpv4(ip: String): Boolean {
    val octets = ip.split(".").map { it.toIntOrNull() }
    if (octets.size != 4 || octets.any { it == null || it < 0 || it > 255 }) return true
    val a = octets[0]!!
    val b = octets[1]!!
    return a == 0 || a == 10 || a == 127 || (a == 100 && b in 64..127) || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168)
}

private fun ipv6Groups(ip: String): List<Int>? {
    var text = ip.lowercase()
    Regex("^(.*:)(\\d+\\.\\d+\\.\\d+\\.\\d+)$").find(text)?.let { m ->
        val o = m.groupValues[2].split(".").map { it.toIntOrNull() }
        if (o.any { it == null || it < 0 || it > 255 }) return null
        text = m.groupValues[1] + ((o[0]!! shl 8) or o[1]!!).toString(16) + ":" + ((o[2]!! shl 8) or o[3]!!).toString(16)
    }
    if (!Regex("^[0-9a-f:]+$").matches(text)) return null
    val halves = text.split("::")
    if (halves.size > 2) return null
    fun parse(part: String): List<Int?> = if (part.isEmpty()) emptyList() else part.split(":").map { g -> if (Regex("^[0-9a-f]{1,4}$").matches(g)) g.toInt(16) else null }
    val head = parse(halves[0])
    val tail = if (halves.size == 2) parse(halves[1]) else emptyList()
    val fill = if (halves.size == 2) 8 - head.size - tail.size else 0
    if (fill < 0) return null
    val groups = head + List(fill) { 0 } + tail
    if (groups.size != 8 || groups.any { it == null }) return null
    return groups.map { it!! }
}

private fun embeddedIpv4(ip: String): String? {
    val g = ipv6Groups(ip) ?: return null
    val prefix = g.subList(0, 6)
    val mapped = prefix.subList(0, 5).all { it == 0 } && prefix[5] == 0xffff
    val compatible = prefix.all { it == 0 } && (g[6] != 0 || g[7] > 1)
    val nat64 = prefix[0] == 0x64 && prefix[1] == 0xff9b && prefix.subList(2, 6).all { it == 0 }
    if (!mapped && !compatible && !nat64) return null
    return listOf(g[6] shr 8, g[6] and 0xff, g[7] shr 8, g[7] and 0xff).joinToString(".")
}

fun isPrivateIpv6(ip: String): Boolean {
    val g = ipv6Groups(ip) ?: return true
    embeddedIpv4(ip)?.let { return isPrivateIpv4(it) }
    if (g.all { it == 0 }) return true
    if (g.subList(0, 7).all { it == 0 } && g[7] == 1) return true
    if ((g[0] and 0xfe00) == 0xfc00) return true
    if ((g[0] and 0xffc0) == 0xfe80) return true
    return false
}

fun isPrivateIpLiteral(host: String): Boolean = when {
    Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(host) -> isPrivateIpv4(host)
    ':' in host -> isPrivateIpv6(host)
    else -> false
}
