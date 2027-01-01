package com.iambishistha.omanote.domain.share

import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.normalizeLinkUrl
import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.RichText
import com.iambishistha.omanote.editor.pm.PmBlocks
import com.iambishistha.omanote.editor.pm.PmJson
import com.iambishistha.omanote.editor.pm.PmNode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** A picture that's part of the shared copy, under the name it's uploaded with. */
data class PictureRef(val name: String, val type: String, val width: Int, val height: Int)

/** Where a page's pictures come from as its copy is made. Null: leave it out. */
interface PictureSource {
    /** One of the page's own. [under] is the heading above it, to say which one it is. */
    suspend fun own(objectKey: String, under: String?): PictureRef?
    /** A saved link's picture or site icon. */
    suspend fun remote(address: String): PictureRef?
}

/** An address a line starts with, and where what's written after it begins (null: nothing is). */
private class TypedLink(val url: String, val noteAt: Int?)

private val TYPED = Regex("""\s*((?:https?://|www\.)[^\s<>"]+)""", RegexOption.IGNORE_CASE)

private fun typedLink(text: RichText): TypedLink? {
    val found = TYPED.matchAt(text.text, 0)?.groups?.get(1) ?: return null
    // A name given to a link is the writer's own choice, and code is only code.
    if (text.spans.any { it.start < found.range.last + 1 && it.end > found.range.first && it.mark.type == "code" }) return null
    var address = found.value
    while (address.last() in ".,;:!?'*\u2019\u201d\u2026" || address.last() in ")]}" && address.count { it == '(' } < address.count { it == ')' }.coerceAtLeast(1)) address = address.dropLast(1).ifEmpty { return null }
    val url = normalizeLinkUrl(address) ?: return null
    if ('.' !in url.substringAfter("://").substringBefore('/')) return null
    val end = found.range.first + address.length
    val note = (end until text.text.length).firstOrNull { !text.text[it].isWhitespace() && text.text[it] !in ",;:-\u2013\u2014" }
    return TypedLink(url, note)
}

/** A list's lines that start with an address, and paragraphs that are only one: these show as the page's links do. */
private fun typedLink(block: Block): TypedLink? = when (block) {
    is Block.ListItem -> if (block.continuation) null else typedLink(block.text)
    is Block.Paragraph -> typedLink(block.text)?.takeIf { it.noteAt == null }
    else -> null
}

/** The addresses whose titles and pictures a copy in [linkStyle] shows, in the page's order. */
fun typedAddresses(page: Page, linkStyle: String): List<String> =
    if (linkStyle == "link") emptyList() else blocks(page).mapNotNull { typedLink(it)?.url }.distinct()

private fun blocks(page: Page): List<Block> = runCatching { PmJson.parse(page.docJson) }.getOrNull()?.let(PmBlocks::toBlocks).orEmpty()

/**
 * The page as readers get it: only what the viewer shows, in the form `viewer.js` draws. Everything else about
 * the page (ids, tags, folders, due dates, who and where) stays on the device. [previews] are of its [typedAddresses];
 * a line without one stays as it was typed.
 */
suspend fun shareSnapshot(
    page: Page, todos: List<Todo>, bookmarks: List<Bookmark>, linkStyle: String, updatedAt: Long, pictures: PictureSource, previews: Map<String, LinkPreview> = emptyMap(),
): JsonObject {
    val todosByKey = todos.filter { it.clientKey != null }.associateBy { it.clientKey }
    val bookmarksByKey = bookmarks.filter { it.clientKey != null }.associateBy { it.clientKey }
    val out = mutableListOf<JsonObject>()
    // Empty lines are room the writer left: they go out between two blocks, never at the start or the end.
    var blanks = 0
    fun block(kind: String, fill: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) {
        if (out.isNotEmpty()) repeat(blanks) { out += buildJsonObject { put("k", "p"); put("text", words(RichText(" "))) } }
        blanks = 0
        out += buildJsonObject { put("k", kind); fill() }
    }

    suspend fun link(url: String, title: String?, site: String?, description: String?, icon: String?, picture: String?): JsonObject {
        val iconRef = icon?.takeIf { it.isNotBlank() }?.let { pictures.remote(it) }
        val pictureRef = if (linkStyle == "link") null else picture?.takeIf { it.isNotBlank() }?.let { pictures.remote(it) }
        return buildJsonObject {
            put("url", url)
            put("title", title?.trim().orEmpty().ifEmpty { url })
            site?.trim()?.takeIf { it.isNotEmpty() }?.let { put("site", it) }
            if (linkStyle == "card") description?.trim()?.takeIf { it.isNotEmpty() }?.let { put("description", it) }
            iconRef?.let { put("icon", json(it)) }
            pictureRef?.let { put("picture", json(it)) }
        }
    }
    /** The words are kept beside it, for a viewer that doesn't know these. */
    suspend fun typed(b: Block, text: RichText): Map<String, JsonElement> {
        val typed = (if (linkStyle == "link") null else typedLink(b)) ?: return emptyMap()
        val p = previews[typed.url] ?: return emptyMap()
        val link = link(typed.url, p.title, p.siteName, p.description, p.faviconUrl, p.thumbnailUrl)
        return if (typed.noteAt == null) mapOf("link" to link) else mapOf("link" to link, "note" to words(text, typed.noteAt))
    }

    var heading: String? = null
    var quote: Int? = null
    for (b in blocks(page)) {
        when (b) {
            is Block.Heading -> { heading = b.text.text.trim().ifEmpty { null }; block("h") { put("level", b.level.coerceIn(1, 4)); put("text", words(b.text)) } }
            is Block.Paragraph -> if (b.text.text.isBlank()) blanks++ else {
                val typed = typed(b, b.text)
                block("p") { put("text", words(b.text)); typed.forEach { (k, v) -> put(k, v) } }
            }
            is Block.ListItem -> {
                val before = out.lastOrNull()
                val typed = typed(b, b.text)
                if (b.continuation && before != null && (before["k"] as JsonPrimitive).content == "li") {
                    val more = JsonArray((before["text"] as JsonArray) + buildJsonObject { put("t", "\n") } + words(b.text))
                    val note = if ("link" !in before) emptyMap() else mapOf("note" to ((before["note"] as? JsonArray)?.let { JsonArray(it + buildJsonObject { put("t", "\n") } + words(b.text)) } ?: words(b.text)))
                    out[out.lastIndex] = JsonObject(before + ("text" to more) + note)
                } else block("li") {
                    if (b.startsList && b.depth == 0) put("first", true)
                    put("ordered", b.ordered)
                    put("depth", b.depth)
                    if (b.startsList && b.ordered) (b.listAttrs?.get("start") as? JsonPrimitive)?.intOrNull?.let { put("n", it) }
                    put("text", words(b.text))
                    typed.forEach { (k, v) -> put(k, v) }
                }
            }
            is Block.Quote -> block("quote") { if (b.group == quote) put("more", true); put("text", words(b.text)) }
            is Block.CodeBlock -> block("code") { put("text", b.code) }
            is Block.Divider -> block("hr")
            is Block.TodoBlock -> {
                val todo = todosByKey[b.todoKey]
                val text = if (todo == null || todo.title == b.text.text) b.text else RichText(todo.title)
                if (text.text.isNotBlank()) block("check") { put("done", todo?.status == "done"); put("text", words(text)) }
            }
            is Block.BookmarkBlock -> {
                val saved = bookmarksByKey[b.bookmarkKey]
                val url = (saved?.url ?: "").ifBlank { b.url }.trim()
                if (url.isNotEmpty()) {
                    val link = link(url, saved?.title, saved?.siteName, saved?.description, saved?.faviconUrl, saved?.thumbnailUrl)
                    block("link") { link.forEach { (k, v) -> put(k, v) } }
                }
            }
            is Block.ImageBlock -> b.objectKey?.let { pictures.own(it, heading) }?.let { ref ->
                block("image") { put("alt", b.alt); b.width?.let { put("width", it) }; put("picture", json(ref)) }
            }
            // Something this app can only show, not edit: its words, at least.
            is Block.Opaque -> plain(b.node).takeIf { it.isNotBlank() }?.let { block("p") { put("text", words(RichText(it))) } }
        }
        quote = (b as? Block.Quote)?.group
    }
    return buildJsonObject {
        put("v", 1)
        put("linkStyle", linkStyle)
        put("updatedAt", updatedAt)
        put("blocks", JsonArray(out))
    }
}

/** The page's icon, if it's one a browser can show: an emoji. A line icon is only a name. */
fun publicIcon(icon: String?): String = icon?.trim()?.takeIf { i -> i.length <= 32 && i.any { it.code > 0xFF } }.orEmpty()

private fun json(ref: PictureRef): JsonElement = buildJsonObject { put("n", ref.name); put("type", ref.type); put("w", ref.width); put("h", ref.height) }

private fun plain(node: PmNode): String = node.text ?: node.content.orEmpty().joinToString(if (node.content.orEmpty().any { it.content != null }) "\n" else "") { plain(it) }

private val MARKS = mapOf("bold" to "b", "italic" to "i", "strike" to "s", "code" to "c")

/** Runs of text that share the same formatting, from [start] on. */
private fun words(text: RichText, start: Int = 0): JsonArray {
    val cuts = (text.spans.flatMap { listOf(it.start, it.end) } + start + text.text.length).filter { it in start..text.text.length }.toSortedSet().toList()
    return JsonArray(cuts.zipWithNext { from, to ->
        val here = text.spans.filter { it.start <= from && it.end >= to }.map { it.mark }
        buildJsonObject {
            put("t", text.text.substring(from, to))
            here.mapNotNull { MARKS[it.type] }.sorted().joinToString("").takeIf { it.isNotEmpty() }?.let { put("m", it) }
            here.firstOrNull { it.type == "link" }?.let { (it.attrs?.get("href") as? JsonPrimitive)?.content }?.let { put("h", it) }
        }
    })
}
