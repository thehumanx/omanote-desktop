package com.iambishistha.omanote.editor.pm

import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.RichText
import com.iambishistha.omanote.editor.model.Span
import com.iambishistha.omanote.editor.model.normalizeSpans
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * ProseMirror page document <-> flat editor blocks.
 *
 * Lossless by construction: each top-level node is converted, converted back, and compared. Any
 * node that doesn't come back identical is kept whole as [Block.Opaque].
 */
object PmBlocks {
    /**
     * Mark order inside a text node's `marks` array. ProseMirror sorts marks by schema rank, and
     * in the web editor Link has priority 1000, so it ranks first; the rest follow StarterKit's
     * registration order. Unknown marks sort after these, by name.
     */
    private val MARK_RANK = listOf("link", "bold", "code", "italic", "strike", "underline")

    fun toBlocks(doc: PmNode): List<Block> {
        var group = 0
        return doc.content.orEmpty().flatMap { node ->
            val converted = convertTop(node, group++)
            if (converted != null && rebuild(converted) == listOf(node)) converted
            else listOf(Block.Opaque(node = node))
        }
    }

    fun toDoc(blocks: List<Block>, original: PmNode?): PmNode {
        val content = rebuild(blocks)
        return PmNode(
            type = "doc",
            attrs = original?.attrs,
            content = if (content.isEmpty() && original != null && original.content == null) null else content,
            extra = original?.extra,
        )
    }

    // ---------------------------------------------------------------- doc -> blocks

    private fun convertTop(node: PmNode, group: Int): List<Block>? {
        if (node.text != null || node.marks != null) return null
        val attrs = node.attrs
        return when (node.type) {
            "paragraph" -> listOf(Block.Paragraph(text = inline(node.content) ?: return null, nodeAttrs = attrs, extra = node.extra))
            "heading" -> {
                val level = (attrs?.get("level") as? JsonPrimitive)?.intOrNull ?: return null
                listOf(Block.Heading(level = level, text = inline(node.content) ?: return null, nodeAttrs = attrs, extra = node.extra))
            }
            "bulletList", "orderedList" -> flattenList(node, 0)
            "blockquote" -> {
                val paragraphs = node.content ?: return null
                if (paragraphs.isEmpty() || node.extra != null) return null
                paragraphs.map { p ->
                    if (p.type != "paragraph" || p.text != null || p.marks != null) return null
                    Block.Quote(group = group, text = inline(p.content) ?: return null, quoteAttrs = attrs, nodeAttrs = p.attrs, extra = p.extra)
                }
            }
            "codeBlock" -> {
                val code = when (val c = node.content) {
                    null -> ""
                    else -> c.singleOrNull()?.takeIf { it.type == "text" && it.marks == null && it.attrs == null && it.extra == null }?.text ?: return null
                }
                val language = (attrs?.get("language") as? JsonPrimitive)?.contentOrNull
                listOf(Block.CodeBlock(language = language, code = code, nodeAttrs = attrs, extra = node.extra))
            }
            "horizontalRule" -> if (node.content == null) listOf(Block.Divider(nodeAttrs = attrs, extra = node.extra)) else null
            "pageTodo" -> listOf(
                Block.TodoBlock(todoKey = attrs.string("todoKey"), text = inline(node.content) ?: return null, nodeAttrs = attrs, extra = node.extra),
            )
            "pageBookmark" -> if (node.content == null) listOf(
                Block.BookmarkBlock(bookmarkKey = attrs.string("bookmarkKey"), url = attrs.string("url") ?: "", nodeAttrs = attrs, extra = node.extra),
            ) else null
            "pageImage" -> if (node.content == null) listOf(
                Block.ImageBlock(
                    objectKey = attrs.string("objectKey"),
                    alt = attrs.string("alt") ?: "",
                    width = (attrs?.get("width") as? JsonPrimitive)?.intOrNull,
                    bytes = (attrs?.get("bytes") as? JsonPrimitive)?.longOrNull,
                    nodeAttrs = attrs,
                    extra = node.extra,
                ),
            ) else null
            else -> null
        }
    }

    private fun flattenList(list: PmNode, depth: Int): List<Block>? {
        val ordered = list.type == "orderedList"
        val items = list.content ?: return null
        if (items.isEmpty() || list.text != null || list.marks != null) return null
        val out = mutableListOf<Block>()
        items.forEachIndexed { index, item ->
            if (item.type != "listItem" || item.text != null || item.marks != null) return null
            val children = item.content ?: return null
            if (children.isEmpty() || children[0].type != "paragraph") return null
            var seenList = false
            children.forEachIndexed { childIndex, child ->
                when (child.type) {
                    "paragraph" -> {
                        if (seenList || child.attrs != null || child.extra != null || child.marks != null) return null
                        val first = childIndex == 0
                        out += Block.ListItem(
                            ordered = ordered,
                            depth = depth,
                            text = inline(child.content) ?: return null,
                            startsList = first && index == 0,
                            continuation = !first,
                            listAttrs = if (first && index == 0) list.attrs else null,
                            listExtra = if (first && index == 0) list.extra else null,
                            nodeAttrs = if (first) item.attrs else null,
                            extra = if (first) item.extra else null,
                        )
                    }
                    "bulletList", "orderedList" -> {
                        seenList = true
                        out += flattenList(child, depth + 1) ?: return null
                    }
                    else -> return null
                }
            }
        }
        return out
    }

    /** Inline content -> RichText; null when it holds anything but text and hard breaks. */
    private fun inline(content: List<PmNode>?): RichText? {
        if (content == null) return RichText.EMPTY
        if (content.isEmpty()) return null
        val text = StringBuilder()
        val spans = mutableListOf<Span>()
        for (node in content) {
            if (node.attrs != null || node.extra != null || node.content != null) return null
            val piece = when (node.type) {
                "text" -> node.text?.takeIf { it.isNotEmpty() && '\n' !in it } ?: return null
                "hardBreak" -> if (node.text == null) "\n" else return null
                else -> return null
            }
            val start = text.length
            text.append(piece)
            node.marks?.forEach { spans += Span(start, text.length, it) }
        }
        return RichText(text.toString(), normalizeSpans(spans))
    }

    // ---------------------------------------------------------------- blocks -> doc

    private fun rebuild(blocks: List<Block>): List<PmNode> {
        val out = mutableListOf<PmNode>()
        var i = 0
        while (i < blocks.size) {
            when (val block = blocks[i]) {
                is Block.ListItem -> {
                    var end = i
                    while (end < blocks.size && blocks[end] is Block.ListItem) end++
                    out += ListBuilder(blocks.subList(i, end).map { it as Block.ListItem }).build()
                    i = end
                    continue
                }
                is Block.Quote -> {
                    var end = i
                    while (end < blocks.size && (blocks[end] as? Block.Quote)?.group == block.group) end++
                    val quotes = blocks.subList(i, end).map { it as Block.Quote }
                    out += PmNode(
                        type = "blockquote",
                        attrs = block.quoteAttrs,
                        content = quotes.map { PmNode("paragraph", it.nodeAttrs, inlineNodes(it.text), extra = it.extra) },
                    )
                    i = end
                    continue
                }
                is Block.Paragraph -> out += PmNode("paragraph", block.nodeAttrs, inlineNodes(block.text), extra = block.extra)
                is Block.Heading -> out += PmNode(
                    "heading", attrsWith(block.nodeAttrs, "level" to (JsonPrimitive(block.level) to null)), inlineNodes(block.text), extra = block.extra,
                )
                is Block.CodeBlock -> out += PmNode(
                    "codeBlock",
                    attrsWith(block.nodeAttrs, "language" to (JsonPrimitive(block.language) to JsonNull)),
                    if (block.code.isEmpty()) null else listOf(PmNode("text", text = block.code)),
                    extra = block.extra,
                )
                is Block.Divider -> out += PmNode("horizontalRule", block.nodeAttrs, extra = block.extra)
                is Block.TodoBlock -> out += PmNode(
                    "pageTodo", attrsWith(block.nodeAttrs, "todoKey" to (JsonPrimitive(block.todoKey) to JsonNull)), inlineNodes(block.text), extra = block.extra,
                )
                is Block.BookmarkBlock -> out += PmNode(
                    "pageBookmark",
                    attrsWith(
                        block.nodeAttrs,
                        "bookmarkKey" to (JsonPrimitive(block.bookmarkKey) to JsonNull),
                        "url" to (JsonPrimitive(block.url) to JsonPrimitive("")),
                    ),
                    extra = block.extra,
                )
                is Block.ImageBlock -> out += PmNode(
                    "pageImage",
                    attrsWith(
                        block.nodeAttrs,
                        "objectKey" to (JsonPrimitive(block.objectKey) to JsonNull),
                        "alt" to (JsonPrimitive(block.alt) to JsonPrimitive("")),
                        "width" to (JsonPrimitive(block.width) to JsonNull),
                        "bytes" to (JsonPrimitive(block.bytes) to JsonNull),
                    ),
                    extra = block.extra,
                )
                is Block.Opaque -> out += block.node
            }
            i++
        }
        return out
    }

    /**
     * The node's original attrs with the block's current values written in. A key the original
     * didn't have is only added when its value differs from the schema default, so an untouched
     * block reproduces its original attrs exactly. A brand-new block gets every key.
     */
    private fun attrsWith(original: JsonObject?, vararg values: Pair<String, Pair<JsonElement, JsonElement?>>): JsonObject {
        val out = LinkedHashMap<String, JsonElement>(original ?: emptyMap())
        for ((key, valueAndDefault) in values) {
            val (value, default) = valueAndDefault
            if (original == null || key in original || value != default) out[key] = value
        }
        return JsonObject(out)
    }

    private class ListBuilder(private val items: List<Block.ListItem>) {
        private var pos = 0

        private class ItemDraft(val head: Block.ListItem) {
            val content = mutableListOf<PmNode>()
        }

        fun build(): List<PmNode> {
            val lists = mutableListOf<PmNode>()
            while (pos < items.size) lists += buildList(0)
            return lists
        }

        private fun buildList(depth: Int): PmNode {
            val first = items[pos]
            val drafts = mutableListOf<ItemDraft>()
            while (pos < items.size) {
                val item = items[pos]
                val current = drafts.lastOrNull()
                if (item.depth < depth && drafts.isNotEmpty()) break
                if (item.depth > depth && current != null) {
                    current.content += buildList(depth + 1)
                    continue
                }
                // Same depth (or a stray deeper item with no parent, treated as this depth).
                if (item.continuation && current != null) {
                    current.content += PmNode("paragraph", content = inlineNodes(item.text))
                    pos++
                    continue
                }
                if (current != null && (item.startsList || item.ordered != first.ordered)) break
                drafts += ItemDraft(item).also { it.content += PmNode("paragraph", content = inlineNodes(item.text)) }
                pos++
            }
            return PmNode(
                type = if (first.ordered) "orderedList" else "bulletList",
                attrs = first.listAttrs ?: if (!first.startsList && first.ordered) defaultOrderedAttrs else null,
                content = drafts.map { PmNode("listItem", it.head.nodeAttrs, it.content.toList(), extra = it.head.extra) },
                extra = first.listExtra,
            )
        }

        private val defaultOrderedAttrs = JsonObject(mapOf("start" to JsonPrimitive(1), "type" to JsonNull))
    }

    /** RichText -> inline nodes: text split at every mark boundary and hard break, equal neighbours merged. */
    fun inlineNodes(rich: RichText): List<PmNode>? {
        if (rich.text.isEmpty()) return null
        val cuts = sortedSetOf(0, rich.text.length)
        rich.spans.forEach { cuts += it.start.coerceIn(0, rich.text.length); cuts += it.end.coerceIn(0, rich.text.length) }
        rich.text.forEachIndexed { i, c -> if (c == '\n') { cuts += i; cuts += i + 1 } }
        val out = mutableListOf<PmNode>()
        cuts.zipWithNext { a, b ->
            if (a >= b) return@zipWithNext
            val marks = rich.spans.filter { it.start <= a && it.end >= b }.map { it.mark }.distinct()
                .sortedWith(compareBy({ MARK_RANK.indexOf(it.type).let { r -> if (r < 0) Int.MAX_VALUE else r } }, { it.type }))
                .takeIf { it.isNotEmpty() }
            val piece = rich.text.substring(a, b)
            val prev = out.lastOrNull()
            if (piece == "\n") {
                out += PmNode("hardBreak", marks = marks)
            } else if (prev != null && prev.type == "text" && prev.marks == marks) {
                out[out.lastIndex] = prev.copy(text = prev.text + piece)
            } else {
                out += PmNode("text", text = piece, marks = marks)
            }
        }
        return out
    }

    private fun JsonObject?.string(key: String): String? = (this?.get(key) as? JsonPrimitive)?.contentOrNull
}
