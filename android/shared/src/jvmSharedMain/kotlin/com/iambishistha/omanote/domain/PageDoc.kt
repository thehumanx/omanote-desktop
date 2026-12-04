package com.iambishistha.omanote.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Port of src/lib/page-doc.ts: reading a page's ProseMirror JSON without an editor. */

private const val PREVIEW_LENGTH = 200

/** An empty document — what a brand new page starts from. */
fun emptyPageDoc(): String = """{"type":"doc","content":[{"type":"paragraph"}]}"""

private fun parseDoc(docJson: String): JsonObject? = runCatching { Json.parseToJsonElement(docJson) }.getOrNull() as? JsonObject

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.children(): List<JsonObject> = (this["content"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
private fun JsonObject.attr(key: String): JsonElement? = (this["attrs"] as? JsonObject)?.get(key)

private val INLINE_NODES = setOf("text", "hardBreak")
private fun isBlockNode(type: String?) = type != null && type != "text" && type !in INLINE_NODES

/** Plain text, one block per line (pageDocToText). */
fun pageDocToText(docJson: String): String {
    val doc = parseDoc(docJson) ?: return ""
    val lines = mutableListOf<String>()
    fun walk(node: JsonObject, isBlock: Boolean) {
        val text = node.str("text")
        if (text != null) {
            if (lines.isEmpty()) lines += ""
            lines[lines.lastIndex] = lines.last() + text
            return
        }
        if (node.str("type") == "hardBreak") {
            lines += ""
            return
        }
        if (isBlock) lines += ""
        for (child in node.children()) walk(child, isBlockNode(child.str("type")))
    }
    for (child in doc.children()) walk(child, true)
    return lines.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
}

/** The short plaintext extract stored on the row for cards and search. */
fun pageDocToPreview(docJson: String): String {
    val text = pageDocToText(docJson).replace(Regex("\n+"), " · ")
    return if (text.length > PREVIEW_LENGTH) text.substring(0, PREVIEW_LENGTH).trimEnd() + "…" else text
}

/** Hashtags from the title and the body (pageDocToHashtags). */
fun pageDocToHashtags(docJson: String, title: String?): List<String> = parseHashtags(listOf(title ?: "", pageDocToText(docJson)).joinToString("\n"))

data class PageDocStats(val words: Int, val todos: Int, val links: Int, val images: Int)

/** Word and artifact counts, counted the way pageDocToShareBlocks walks the document (pageDocStats). */
fun pageDocStats(docJson: String): PageDocStats {
    var todos = 0
    var links = 0
    var images = 0
    fun walk(node: JsonObject) {
        when (node.str("type")) {
            "heading", "paragraph", "horizontalRule", "codeBlock", "blockquote", "orderedList", "bulletList" -> Unit
            "pageTodo" -> todos++
            "pageBookmark" -> if (!(node.attr("url") as? JsonPrimitive)?.contentOrNullString().isNullOrEmpty()) links++
            "pageImage" -> if (!(node.attr("objectKey") as? JsonPrimitive)?.contentOrNullString().isNullOrEmpty()) images++
            else -> node.children().forEach(::walk)
        }
    }
    parseDoc(docJson)?.children()?.forEach(::walk)
    val words = pageDocToText(docJson).split(Regex("[$JS_SPACE]+")).count { it.isNotEmpty() }
    return PageDocStats(words, todos, links, images)
}

private fun JsonPrimitive.contentOrNullString(): String? = if (isString) content else null
