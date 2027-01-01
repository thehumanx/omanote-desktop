package com.iambishistha.omanote.data.io

import com.iambishistha.omanote.domain.RichSegment
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.richTextSegments
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * The export's readable copies (spec 2026-11-20-android-readable-export): `omanote.html`, one page
 * to look at with no scripts, and `markdown/`, files other notes apps can import. Both are made
 * from the same ExportV2Data as data.json, and point at its `images/` folder. Import ignores them.
 */

/** Where the readable page sits in the zip. */
const val READABLE_HTML_ENTRY = "omanote.html"

/** A page's content as blocks, read from its ProseMirror document; shared by the HTML and the Markdown. */
private sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Paragraph(val text: String) : Block
    data class ListItem(val ordered: Boolean, val depth: Int, val text: String) : Block
    data class Quote(val text: String) : Block
    data class Code(val code: String) : Block
    data object Divider : Block
    data class Check(val done: Boolean, val text: String) : Block
    data class Link(val url: String, val title: String) : Block
    data class Picture(val file: String?, val alt: String) : Block
}

private class Lookup(data: ExportV2Data) {
    val todosByKey = data.todos.orEmpty().filter { it.clientKey != null }.associateBy { it.clientKey }
    val bookmarksByKey = data.bookmarks.orEmpty().filter { it.clientKey != null }.associateBy { it.clientKey }
    val imageFiles = data.images.orEmpty().associate { it.key to it.file }
}

private fun JsonObject.type() = (this["type"] as? JsonPrimitive)?.content
private fun JsonObject.children() = (this["content"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
private fun JsonObject.attr(key: String) = ((this["attrs"] as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The text of a node's inline content; a hard break is a new line. */
private fun JsonObject.inlineText(): String = children().joinToString("") { c ->
    when (c.type()) {
        "text" -> (c["text"] as? JsonPrimitive)?.content.orEmpty()
        "hardBreak" -> "\n"
        else -> c.inlineText()
    }
}

private fun pageBlocks(docJson: String, lookup: Lookup): List<Block> {
    val doc = runCatching { Json.parseToJsonElement(docJson) as? JsonObject }.getOrNull() ?: return emptyList()
    val out = mutableListOf<Block>()
    fun list(node: JsonObject, depth: Int) {
        val ordered = node.type() == "orderedList"
        for (item in node.children()) for (part in item.children()) {
            when (part.type()) {
                "bulletList", "orderedList" -> list(part, depth + 1)
                else -> part.inlineText().takeIf { it.isNotBlank() }?.let { out += Block.ListItem(ordered, depth, it) }
            }
        }
    }
    for (node in doc.children()) when (node.type()) {
        "heading" -> out += Block.Heading(((node["attrs"] as? JsonObject)?.get("level") as? JsonPrimitive)?.intOrNull?.coerceIn(1, 4) ?: 2, node.inlineText())
        "paragraph" -> node.inlineText().takeIf { it.isNotBlank() }?.let { out += Block.Paragraph(it) }
        "bulletList", "orderedList" -> list(node, 0)
        "blockquote" -> node.children().forEach { p -> p.inlineText().takeIf { it.isNotBlank() }?.let { out += Block.Quote(it) } }
        "codeBlock" -> out += Block.Code(node.inlineText())
        "horizontalRule" -> out += Block.Divider
        "pageTodo" -> out += Block.Check(lookup.todosByKey[node.attr("todoKey")]?.status == "done", node.inlineText())
        "pageBookmark" -> node.attr("url")?.takeIf { it.isNotBlank() }?.let { url ->
            out += Block.Link(url, lookup.bookmarksByKey[node.attr("bookmarkKey")]?.title?.takeIf { it.isNotBlank() } ?: url)
        }
        "pageImage" -> out += Block.Picture(node.attr("objectKey")?.let { lookup.imageFiles[it] }, node.attr("alt").orEmpty())
        else -> node.inlineText().takeIf { it.isNotBlank() }?.let { out += Block.Paragraph(it) }
    }
    return out
}

private fun escape(s: String) = buildString(s.length) {
    for (ch in s) when (ch) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&#39;")
        else -> append(ch)
    }
}

/** Only web addresses become links; anything else (a javascript: address) stays text. */
private fun isWebAddress(url: String) = url.trim().let { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }

private fun link(url: String, label: String) = if (isWebAddress(url)) """<a href="${escape(url.trim())}">${escape(label)}</a>""" else escape(label)

private fun styledHtml(seg: RichSegment.Styled): String {
    val words = seg.href?.let { link(it, seg.text) } ?: escape(seg.text)
    return listOf("code" to "code", "strike" to "s", "italic" to "em", "bold" to "strong").fold(words) { html, (mark, tag) -> if (mark in seg.marks) "<$tag>$html</$tag>" else html }
}

/** One line of the app's inline formatting (**bold**, *italic*, `code`, links) as HTML. */
private fun inlineHtml(text: String): String = text.split('\n').joinToString("<br>") { line ->
    richTextSegments(line).joinToString("") { seg ->
        when (seg) {
            is RichSegment.Text -> escape(seg.text)
            is RichSegment.Bold -> "<strong>${escape(seg.text)}</strong>"
            is RichSegment.Italic -> "<em>${escape(seg.text)}</em>"
            is RichSegment.Styled -> styledHtml(seg)
            is RichSegment.Code -> "<code>${escape(seg.text)}</code>"
            is RichSegment.Link -> link(seg.href, seg.label)
            is RichSegment.Hashtag -> escape("#${seg.name}")
            is RichSegment.Mention -> escape(seg.email)
        }
    }
}

private fun title(t: String?, fallback: String) = t?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

private fun todoLine(t: Todo) = buildString {
    append(t.title)
    t.dueDateKey?.let { append(" (due $it${t.dueTime?.let { time -> " $time" } ?: ""})") }
}

private fun todoFolderName(t: Todo, data: ExportV2Data) =
    t.folderName ?: data.todoFolders.orEmpty().firstOrNull { it.id == t.folderId }?.name ?: "Others"

/** What sits outside a page: a page's todos and links show only inside it, as in the app. */
private fun looseTodos(data: ExportV2Data) = data.todos.orEmpty().filter { it.pageId == null }
private fun looseBookmarks(data: ExportV2Data) = data.bookmarks.orEmpty().filter { it.pageId == null }

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

/** "20 November 2026" from the export's timestamp. */
private fun exportedOn(data: ExportV2Data, zone: ZoneId): String =
    runCatching { Instant.parse(data.exportedAt).atZone(zone).format(DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH)) }.getOrDefault(data.exportedAt.orEmpty())
private fun eventsByDay(data: ExportV2Data, zone: ZoneId) =
    data.events.orEmpty().filter { it.sourceType != "todo_completed" }.sortedByDescending { it.loggedAt }
        .groupBy { Instant.ofEpochMilli(it.loggedAt).atZone(zone).toLocalDate().toString() }

private const val CSS = """
:root{color-scheme:light dark;--ink:#18181b;--muted:#71717a;--line:#e4e4e7;--bg:#fafafa;--card:#fff}
@media (prefers-color-scheme:dark){:root{--ink:#f4f4f5;--muted:#a1a1aa;--line:#27272a;--bg:#09090b;--card:#18181b}}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.6 system-ui,-apple-system,"Segoe UI",sans-serif}
main{max-width:760px;margin:0 auto;padding:32px 16px 64px}
h1{font-size:28px;margin:0 0 4px}h2{font-size:22px;margin:40px 0 12px}h3{font-size:17px;margin:24px 0 8px}
.muted{color:var(--muted);font-size:14px}nav a{margin-right:14px}
article{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:16px 18px;margin:12px 0}
article h3{margin-top:0}ul{padding-left:22px}li{margin:2px 0}.done{color:var(--muted);text-decoration:line-through}
blockquote{margin:8px 0;padding-left:12px;border-left:3px solid var(--line);color:var(--muted)}
pre{background:var(--bg);border:1px solid var(--line);border-radius:8px;padding:10px;overflow:auto}
img{max-width:100%;border-radius:10px}hr{border:0;border-top:1px solid var(--line)}a{color:inherit}
"""

/** The whole export as one page to read: no scripts, light and dark, pictures from images/. */
fun readableHtml(data: ExportV2Data, zone: ZoneId): String {
    val lookup = Lookup(data)
    val h = StringBuilder()
    h.append("<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
    h.append("<title>omanote export</title><style>").append(CSS.trim()).append("</style></head><body><main>")
    h.append("<h1>omanote</h1><p class=\"muted\">Exported ${escape(exportedOn(data, zone))}. A copy to read; importing uses data.json.</p>")
    h.append("<nav><a href=\"#todos\">Todos</a><a href=\"#notes\">Notes</a><a href=\"#pages\">Pages</a><a href=\"#links\">Links</a><a href=\"#events\">Events</a></nav>")

    h.append("<h2 id=\"todos\">Todos</h2>")
    for ((folder, todos) in looseTodos(data).groupBy { todoFolderName(it, data) }) {
        h.append("<h3>${escape(folder)}</h3><ul>")
        for (t in todos.sortedWith(compareBy({ it.status == "done" }, { it.dueDateKey ?: "9999" }))) {
            val done = t.status == "done"
            h.append("<li${if (done) " class=\"done\"" else ""}>${escape(todoLine(t))}</li>")
        }
        h.append("</ul>")
    }

    h.append("<h2 id=\"notes\">Notes</h2>")
    for ((folder, notes) in data.notes.orEmpty().groupBy { it.folderName ?: "Uncategorized" }) {
        h.append("<h3>${escape(folder)}</h3>")
        for (n in notes) {
            h.append("<article>")
            n.title?.takeIf { it.isNotBlank() }?.let { h.append("<h3>${escape(it)}</h3>") }
            h.append("<p>${inlineHtml(n.body)}</p><p class=\"muted\">${escape(n.createdDateKey)}</p></article>")
        }
    }

    h.append("<h2 id=\"pages\">Pages</h2>")
    for (p in data.pages.orEmpty()) {
        h.append("<article><h3>${escape(title(p.title, "Untitled page"))}</h3>")
        var open: Boolean? = null // the list being written: ordered or not
        fun closeList() { open?.let { h.append(if (it) "</ol>" else "</ul>") }; open = null }
        for (b in pageBlocks(p.docJson, lookup)) {
            if (b !is Block.ListItem) closeList()
            when (b) {
                is Block.Heading -> h.append("<h4>${inlineHtml(b.text)}</h4>")
                is Block.Paragraph -> h.append("<p>${inlineHtml(b.text)}</p>")
                is Block.ListItem -> {
                    if (open != b.ordered) { closeList(); h.append(if (b.ordered) "<ol>" else "<ul>"); open = b.ordered }
                    h.append("<li style=\"margin-left:${b.depth * 20}px\">${inlineHtml(b.text)}</li>")
                }
                is Block.Quote -> h.append("<blockquote>${inlineHtml(b.text)}</blockquote>")
                is Block.Code -> h.append("<pre><code>${escape(b.code)}</code></pre>")
                Block.Divider -> h.append("<hr>")
                is Block.Check -> h.append("<p><input type=\"checkbox\" disabled${if (b.done) " checked" else ""}> ${escape(b.text)}</p>")
                is Block.Link -> h.append("<p>${link(b.url, b.title)}</p>")
                is Block.Picture -> if (b.file != null) h.append("<p><img src=\"${escape(b.file)}\" alt=\"${escape(b.alt)}\"></p>")
            }
        }
        closeList()
        h.append("<p class=\"muted\">${escape(p.createdDateKey)}</p></article>")
    }

    h.append("<h2 id=\"links\">Links</h2>")
    val categories = data.bookmarkCategories.orEmpty().associate { it.id to it.name }
    for ((category, links) in looseBookmarks(data).groupBy { categories[it.categoryId] ?: "Saved" }) {
        h.append("<h3>${escape(category)}</h3><ul>")
        for (b in links) {
            val site = b.siteName?.takeIf { it.isNotBlank() }?.let { " <span class=\"muted\">${escape(it)}</span>" }.orEmpty()
            h.append("<li>${link(b.url, title(b.title, b.url))}$site<br><span class=\"muted\">${escape(b.url)}</span></li>")
        }
        h.append("</ul>")
    }

    h.append("<h2 id=\"events\">Events</h2>")
    for ((day, events) in eventsByDay(data, zone)) {
        h.append("<h3>${escape(day)}</h3><ul>")
        for (e in events) {
            val time = Instant.ofEpochMilli(e.loggedAt).atZone(zone).format(TIME)
            h.append("<li>${escape(time)} ${escape(e.label)}${e.notes?.takeIf { it.isNotBlank() }?.let { " <span class=\"muted\">${escape(it)}</span>" }.orEmpty()}</li>")
        }
        h.append("</ul>")
    }
    h.append("</main></body></html>\n")
    return h.toString()
}

/** A title as a file name any file system takes: no path or reserved characters, not too long. */
private fun safeName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "-").replace(Regex("\\s+"), " ").trim().trim('.').take(80).ifEmpty { "Untitled" }

/** Names taken in one folder: a second "Tiny house" becomes "Tiny house 2". */
private class Names {
    private val taken = mutableSetOf<String>()
    fun claim(dir: String, name: String): String {
        var candidate = "$dir/$name.md"
        var n = 2
        while (!taken.add(candidate.lowercase())) candidate = "$dir/$name ${n++}.md"
        return candidate
    }
}

/** The export as Markdown files, path → text: todos, links and events in one file each, a file per note and page. */
fun readableMarkdown(data: ExportV2Data, zone: ZoneId): Map<String, String> {
    val lookup = Lookup(data)
    val out = linkedMapOf<String, String>()
    val names = Names()

    out["markdown/todos.md"] = buildString {
        append("# Todos\n")
        for ((folder, todos) in looseTodos(data).groupBy { todoFolderName(it, data) }) {
            append("\n## $folder\n\n")
            for (t in todos.sortedWith(compareBy({ it.status == "done" }, { it.dueDateKey ?: "9999" }))) {
                append("- [${if (t.status == "done") "x" else " "}] ${todoLine(t)}\n")
            }
        }
    }

    for (n in data.notes.orEmpty()) {
        val folder = safeName(n.folderName ?: "Uncategorized")
        val name = safeName(title(n.title, n.body.lineSequence().firstOrNull { it.isNotBlank() } ?: "Untitled note"))
        out[names.claim("markdown/notes/$folder", name)] = buildString {
            n.title?.takeIf { it.isNotBlank() }?.let { append("# $it\n\n") }
            append(n.body.trimEnd()).append("\n")
            if (n.tags.isNotEmpty()) append("\n").append(n.tags.joinToString(" ") { "#$it" }).append("\n")
        }
    }

    for (p in data.pages.orEmpty()) {
        val name = safeName(title(p.title, "Untitled page"))
        out[names.claim("markdown/pages", name)] = buildString {
            append("# ${title(p.title, "Untitled page")}\n")
            for (b in pageBlocks(p.docJson, lookup)) {
                when (b) {
                    is Block.Heading -> append("\n${"#".repeat(b.level)} ${b.text}\n")
                    is Block.Paragraph -> append("\n${b.text}\n")
                    is Block.ListItem -> append("${"  ".repeat(b.depth)}${if (b.ordered) "1." else "-"} ${b.text}\n")
                    is Block.Quote -> append("\n> ${b.text.replace("\n", "\n> ")}\n")
                    is Block.Code -> append("\n```\n${b.code}\n```\n")
                    Block.Divider -> append("\n---\n")
                    is Block.Check -> append("- [${if (b.done) "x" else " "}] ${b.text}\n")
                    is Block.Link -> append("\n[${b.title}](${b.url})\n")
                    // From markdown/pages/, the zip's images/ folder is two levels up.
                    is Block.Picture -> if (b.file != null) append("\n![${b.alt}](../../${b.file})\n")
                }
            }
        }
    }

    val categories = data.bookmarkCategories.orEmpty().associate { it.id to it.name }
    out["markdown/links.md"] = buildString {
        append("# Links\n")
        for ((category, links) in looseBookmarks(data).groupBy { categories[it.categoryId] ?: "Saved" }) {
            append("\n## $category\n\n")
            for (b in links) append("- [${title(b.title, b.url)}](${b.url})${b.siteName?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()}\n")
        }
    }

    out["markdown/events.md"] = buildString {
        append("# Events\n")
        for ((day, events) in eventsByDay(data, zone)) {
            append("\n## $day\n\n")
            for (e in events) append("- ${Instant.ofEpochMilli(e.loggedAt).atZone(zone).format(TIME)} ${e.label}${e.notes?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()}\n")
        }
    }
    return out
}

/** Where the browser bookmarks file sits in the zip. */
const val BOOKMARKS_HTML_ENTRY = "bookmarks.html"

/**
 * Every saved link in the Netscape bookmarks format that Chrome, Firefox, Safari and most
 * read-later apps import: one folder per category, then one per page for the links inside pages.
 * Only web addresses go in.
 */
fun bookmarksHtml(data: ExportV2Data): String {
    val categories = data.bookmarkCategories.orEmpty().associate { it.id to it.name }
    val pages = data.pages.orEmpty().associateBy { it.id }
    val links = data.bookmarks.orEmpty().filter { isWebAddress(it.url) }
    val folders = links.filter { it.pageId == null }.groupBy { categories[it.categoryId] ?: "Saved" } +
        links.filter { it.pageId != null }.groupBy { title(pages[it.pageId]?.title, "Untitled page") }
    return buildString {
        append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        append("    <DT><H3>omanote</H3>\n    <DL><p>\n")
        for ((folder, items) in folders) {
            append("        <DT><H3>${escape(folder)}</H3>\n        <DL><p>\n")
            for (b in items) {
                val added = if (b.createdAt > 0) " ADD_DATE=\"${b.createdAt / 1000}\"" else ""
                append("            <DT><A HREF=\"${escape(b.url.trim())}\"$added>${escape(title(b.title, b.url))}</A>\n")
                b.description?.takeIf { it.isNotBlank() }?.let { append("            <DD>${escape(it.trim())}\n") }
            }
            append("        </DL><p>\n")
        }
        append("    </DL><p>\n</DL><p>\n")
    }
}
