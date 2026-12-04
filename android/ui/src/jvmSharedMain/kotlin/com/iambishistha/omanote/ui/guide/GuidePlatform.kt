package com.iambishistha.omanote.ui.guide

/**
 * Which app is reading the guide. One set of topics serves the phone, the desktop and the website
 * (spec 2026-12-04-apps-only-website-and-desktop-releases-design §1): a paragraph that applies to
 * one of them sits between `<!-- phone -->` and `<!-- /phone -->` (or `desktop`), each on its own
 * line. Blocks don't nest. The site's parser (src/content/guide/app-guide.ts) reads the same syntax.
 */
enum class GuidePlatform(val marker: String) { Phone("phone"), Desktop("desktop") }

private val MARKER = Regex("""^<!--\s*(/?)([a-z-]+)\s*-->$""")

/** [markdown] as [platform] reads it: shared text plus its own blocks, the other platform's dropped. */
fun guideFor(markdown: String, platform: GuidePlatform): String {
    val out = ArrayList<String>()
    var inside: String? = null
    for (line in markdown.lines()) {
        val m = MARKER.matchEntire(line.trim())
        if (m != null && m.groupValues[2] in GuidePlatform.entries.map { it.marker }) {
            inside = if (m.groupValues[1].isEmpty()) m.groupValues[2] else null
            continue
        }
        if (inside == null || inside == platform.marker) out += line
    }
    return out.joinToString("\n")
}

/** Why [markdown]'s platform markers are broken, or null when they're fine. */
fun checkGuideMarkers(markdown: String): String? {
    val known = GuidePlatform.entries.map { it.marker }
    var open: String? = null
    markdown.lines().forEachIndexed { i, raw ->
        val m = MARKER.matchEntire(raw.trim()) ?: return@forEachIndexed
        val (closing, name) = m.destructured
        val line = i + 1
        when {
            name !in known -> return "line $line: unknown marker \"$name\""
            closing.isEmpty() && open != null -> return "line $line: \"$name\" opens inside \"$open\""
            closing.isEmpty() -> open = name
            open != name -> return "line $line: \"/$name\" closes ${open?.let { "\"$it\"" } ?: "nothing"}"
            else -> open = null
        }
    }
    return open?.let { "\"$it\" is never closed" }
}
