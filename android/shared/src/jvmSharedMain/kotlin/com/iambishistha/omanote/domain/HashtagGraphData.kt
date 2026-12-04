package com.iambishistha.omanote.domain

/** buildHashtagsFromText (src/app/app-provider-logic.ts): hashtags across several fields at once. */
fun buildHashtagsFromText(vararg parts: String?): List<String> = parseHashtags(parts.filter { !it.isNullOrEmpty() }.joinToString(" "))

/** One hashtag on one artifact: the web's `hashtagUsages` row, built on the device. */
data class HashtagUsage(
    val hashtagName: String,
    val artifactType: String,
    val artifactId: String,
    val artifactTitle: String,
    val createdDateKey: String,
    val createdAt: Long,
)

data class HashtagCount(val nameLower: String, val count: Int)

/** A pair of tags used on the same artifact; `a` < `b`. */
data class GraphEdge(val a: String, val b: String, val weight: Int)

/** The graph's tag and usage limits (HASHTAG_GRAPH_TAG_LIMIT, HASHTAG_GRAPH_USAGE_LIMIT). */
const val HASHTAG_GRAPH_TAG_LIMIT = 300
const val HASHTAG_GRAPH_USAGE_LIMIT = 1000

/**
 * What the server keeps in `hashtagUsages`, from the rows the phone has: a note's title and body,
 * a todo's title and notes, an event's label and notes (buildHashtagsFromText), a page's stored
 * hashtags or else its document's. Pass live rows. Newest first, as the server returns them.
 */
fun hashtagUsages(data: DayData): List<HashtagUsage> {
    val out = mutableListOf<HashtagUsage>()
    fun add(type: String, id: String, title: String, key: String, at: Long, tags: List<String>) {
        for (t in tags.map { it.lowercase() }.distinct()) out += HashtagUsage(t, type, id, title, key, at)
    }
    for (n in data.notes) add("note", n.id, n.title?.takeIf { it.isNotBlank() } ?: noteFirstLine(n), n.createdDateKey, n.createdAt, buildHashtagsFromText(n.title, n.body))
    for (t in data.todos) add("todo", t.id, t.title, t.createdDateKey, t.createdAt, buildHashtagsFromText(t.title, t.notes))
    for (e in data.events) add("event", e.id, e.label, e.createdDateKey, e.createdAt, buildHashtagsFromText(e.label, e.notes))
    for (p in data.pages) add("page", p.id, p.title?.takeIf { it.isNotBlank() } ?: "Untitled", p.createdDateKey, p.createdAt, p.hashtags ?: pageDocToHashtags(p.docJson, p.title))
    return out.sortedByDescending { it.createdAt }
}

/** listAllUserHashtags: the tags in use, most used first, then by name. */
fun hashtagCounts(usages: List<HashtagUsage>, limit: Int = HASHTAG_GRAPH_TAG_LIMIT): List<HashtagCount> =
    usages.groupingBy { it.hashtagName }.eachCount()
        .map { (name, count) -> HashtagCount(name, count) }
        .sortedWith(compareByDescending<HashtagCount> { it.count }.thenBy { it.nameLower })
        .take(limit)

/** HashtagGraph's edges: every pair of visible tags that share an artifact, weighted by how many. */
fun graphEdges(usages: List<HashtagUsage>, visible: Set<String>): List<GraphEdge> {
    val byArtifact = linkedMapOf<String, MutableSet<String>>()
    for (u in usages) if (u.hashtagName in visible) byArtifact.getOrPut("${u.artifactType}:${u.artifactId}") { linkedSetOf() } += u.hashtagName
    val weights = linkedMapOf<Pair<String, String>, Int>()
    for (names in byArtifact.values) {
        val arr = names.toList()
        for (i in arr.indices) for (j in i + 1 until arr.size) {
            val (a, b) = if (arr[i] < arr[j]) arr[i] to arr[j] else arr[j] to arr[i]
            weights[a to b] = (weights[a to b] ?: 0) + 1
        }
    }
    return weights.map { (k, w) -> GraphEdge(k.first, k.second, w) }
}
