package com.iambishistha.omanote.editor.model

import com.iambishistha.omanote.editor.pm.PmNode
import kotlinx.serialization.json.JsonObject
import java.util.UUID

fun newBlockId(): String = UUID.randomUUID().toString()

/**
 * The editor's flat view of a document: one entry per editable line-level block.
 *
 * `nodeAttrs` and `extra` carry the original ProseMirror node's attrs and unmodelled keys so
 * writing back loses nothing. `id`s are editor-only and never serialised.
 */
sealed interface Block {
    val id: String
    val nodeAttrs: JsonObject?
    val extra: JsonObject?

    data class Paragraph(
        override val id: String = newBlockId(),
        val text: RichText = RichText.EMPTY,
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    data class Heading(
        override val id: String = newBlockId(),
        val level: Int,
        val text: RichText = RichText.EMPTY,
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    /**
     * One paragraph of a list item. `startsList` marks the first item of a list node (two lists
     * in a row stay two lists); `continuation` marks a second paragraph inside the same item.
     * `listAttrs`/`listExtra` belong to the list node and sit on its first item.
     */
    data class ListItem(
        override val id: String = newBlockId(),
        val ordered: Boolean,
        val depth: Int = 0,
        val text: RichText = RichText.EMPTY,
        val startsList: Boolean = false,
        val continuation: Boolean = false,
        val listAttrs: JsonObject? = null,
        val listExtra: JsonObject? = null,
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    /** One paragraph of a blockquote; consecutive quotes with the same `group` form one blockquote. */
    data class Quote(
        override val id: String = newBlockId(),
        val group: Int,
        val text: RichText = RichText.EMPTY,
        val quoteAttrs: JsonObject? = null,
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    data class CodeBlock(
        override val id: String = newBlockId(),
        val language: String? = null,
        val code: String = "",
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    data class Divider(
        override val id: String = newBlockId(),
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    data class TodoBlock(
        override val id: String = newBlockId(),
        val todoKey: String? = null,
        val text: RichText = RichText.EMPTY,
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    data class BookmarkBlock(
        override val id: String = newBlockId(),
        val bookmarkKey: String? = null,
        val url: String = "",
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    data class ImageBlock(
        override val id: String = newBlockId(),
        val objectKey: String? = null,
        val alt: String = "",
        val width: Int? = null,
        val bytes: Long? = null,
        override val nodeAttrs: JsonObject? = null,
        override val extra: JsonObject? = null,
    ) : Block

    /** A node the editor can't reproduce exactly: shown read-only and written back unchanged. */
    data class Opaque(
        override val id: String = newBlockId(),
        val node: PmNode,
    ) : Block {
        override val nodeAttrs: JsonObject? get() = null
        override val extra: JsonObject? get() = null
    }
}

/** The editable text of a block, or null for blocks without inline text. */
val Block.richText: RichText?
    get() = when (this) {
        is Block.Paragraph -> text
        is Block.Heading -> text
        is Block.ListItem -> text
        is Block.Quote -> text
        is Block.TodoBlock -> text
        else -> null
    }

fun Block.withText(text: RichText): Block = when (this) {
    is Block.Paragraph -> copy(text = text)
    is Block.Heading -> copy(text = text)
    is Block.ListItem -> copy(text = text)
    is Block.Quote -> copy(text = text)
    is Block.TodoBlock -> copy(text = text)
    else -> this
}

fun Block.withId(id: String): Block = when (this) {
    is Block.Paragraph -> copy(id = id)
    is Block.Heading -> copy(id = id)
    is Block.ListItem -> copy(id = id)
    is Block.Quote -> copy(id = id)
    is Block.CodeBlock -> copy(id = id)
    is Block.Divider -> copy(id = id)
    is Block.TodoBlock -> copy(id = id)
    is Block.BookmarkBlock -> copy(id = id)
    is Block.ImageBlock -> copy(id = id)
    is Block.Opaque -> copy(id = id)
}

/** Equality on everything except editor-only ids. */
fun List<Block>.sameContentAs(other: List<Block>): Boolean =
    size == other.size && indices.all { this[it].withId("") == other[it].withId("") }
