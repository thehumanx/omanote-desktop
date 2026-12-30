package com.iambishistha.omanote.domain.share

import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.Todo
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

/**
 * The page as readers get it: only what the viewer shows, in the form `viewer.js` draws. Everything else about
 * the page (ids, tags, folders, due dates, who and where) stays on the device.
 */
suspend fun shareSnapshot(page: Page, todos: List<Todo>, bookmarks: List<Bookmark>, linkStyle: String, updatedAt: Long, pictures: PictureSource): JsonObject {
    val todosByKey = todos.filter { it.clientKey != null }.associateBy { it.clientKey }
    val bookmarksByKey = bookmarks.filter { it.clientKey != null }.associateBy { it.clientKey }
    val out = mutableListOf<JsonObject>()
    fun block(kind: String, fill: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) { out += buildJsonObject { put("k", kind); fill() } }

    var heading: String? = null
    var quote: Int? = null
    val doc = runCatching { PmJson.parse(page.docJson) }.getOrNull()
    for (b in doc?.let(PmBlocks::toBlocks).orEmpty()) {
        when (b) {
            is Block.Heading -> { heading = b.text.text.trim().ifEmpty { null }; block("h") { put("level", b.level.coerceIn(1, 4)); put("text", words(b.text)) } }
            is Block.Paragraph -> if (b.text.text.isNotBlank()) block("p") { put("text", words(b.text)) }
            is Block.ListItem -> {
                val before = out.lastOrNull()
                if (b.continuation && before != null && (before["k"] as JsonPrimitive).content == "li") {
                    val more = JsonArray((before["text"] as JsonArray) + buildJsonObject { put("t", "\n") } + words(b.text))
                    out[out.lastIndex] = JsonObject(before + ("text" to more))
                } else block("li") {
                    if (b.startsList && b.depth == 0) put("first", true)
                    put("ordered", b.ordered)
                    put("depth", b.depth)
                    if (b.startsList && b.ordered) (b.listAttrs?.get("start") as? JsonPrimitive)?.intOrNull?.let { put("n", it) }
                    put("text", words(b.text))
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
                    val icon = saved?.faviconUrl?.takeIf { it.isNotBlank() }?.let { pictures.remote(it) }
                    val picture = if (linkStyle == "link") null else saved?.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { pictures.remote(it) }
                    block("link") {
                        put("url", url)
                        put("title", saved?.title?.trim().orEmpty().ifEmpty { url })
                        saved?.siteName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("site", it) }
                        if (linkStyle == "card") saved?.description?.trim()?.takeIf { it.isNotEmpty() }?.let { put("description", it) }
                        icon?.let { put("icon", json(it)) }
                        picture?.let { put("picture", json(it)) }
                    }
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

/** Runs of text that share the same formatting. */
private fun words(text: RichText): JsonArray {
    val cuts = (text.spans.flatMap { listOf(it.start, it.end) } + 0 + text.text.length).filter { it in 0..text.text.length }.toSortedSet().toList()
    return JsonArray(cuts.zipWithNext { from, to ->
        val here = text.spans.filter { it.start <= from && it.end >= to }.map { it.mark }
        buildJsonObject {
            put("t", text.text.substring(from, to))
            here.mapNotNull { MARKS[it.type] }.sorted().joinToString("").takeIf { it.isNotEmpty() }?.let { put("m", it) }
            here.firstOrNull { it.type == "link" }?.let { (it.attrs?.get("href") as? JsonPrimitive)?.content }?.let { put("h", it) }
        }
    })
}
