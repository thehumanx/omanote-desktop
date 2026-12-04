package com.iambishistha.omanote.editor.pm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/** A ProseMirror mark exactly as stored. `attrs` is kept verbatim, nulls included. */
data class PmMark(val type: String, val attrs: JsonObject? = null, val extra: JsonObject? = null)

/**
 * A ProseMirror node exactly as stored in a page's `docJson`.
 *
 * Absent and empty are different here on purpose (`content == null` vs an empty list), and any
 * key this class doesn't model lands in [extra], so a document written by a newer web editor
 * round-trips unchanged.
 */
data class PmNode(
    val type: String,
    val attrs: JsonObject? = null,
    val content: List<PmNode>? = null,
    val text: String? = null,
    val marks: List<PmMark>? = null,
    val extra: JsonObject? = null,
)

object PmJson {
    fun parse(json: String): PmNode = fromElement(Json.parseToJsonElement(json).jsonObject)

    fun stringify(node: PmNode): String = toJsonElement(node).toString()

    fun fromElement(obj: JsonObject): PmNode {
        val extra = LinkedHashMap<String, JsonElement>()
        var type: String? = null
        var attrs: JsonObject? = null
        var content: List<PmNode>? = null
        var text: String? = null
        var marks: List<PmMark>? = null
        for ((key, value) in obj) {
            when {
                key == "type" && value is JsonPrimitive && value.isString -> type = value.content
                key == "attrs" && value is JsonObject -> attrs = value
                key == "content" && value is JsonArray && value.all { it is JsonObject } ->
                    content = value.map { fromElement(it as JsonObject) }
                key == "text" && value is JsonPrimitive && value.isString -> text = value.content
                key == "marks" && value is JsonArray && value.all { it.isMarkObject() } ->
                    marks = value.map { markFromElement(it as JsonObject) }
                else -> extra[key] = value
            }
        }
        return PmNode(
            type = requireNotNull(type) { "ProseMirror node without a string type: $obj" },
            attrs = attrs,
            content = content,
            text = text,
            marks = marks,
            extra = extra.takeIf { it.isNotEmpty() }?.let(::JsonObject),
        )
    }

    fun toJsonElement(node: PmNode): JsonObject = buildJsonObject {
        put("type", JsonPrimitive(node.type))
        node.attrs?.let { put("attrs", it) }
        node.content?.let { children -> put("content", JsonArray(children.map(::toJsonElement))) }
        node.text?.let { put("text", JsonPrimitive(it)) }
        node.marks?.let { marks -> put("marks", JsonArray(marks.map(::markToElement))) }
        node.extra?.forEach { (k, v) -> put(k, v) }
    }

    private fun JsonElement.isMarkObject(): Boolean {
        if (this !is JsonObject) return false
        val t = this["type"]
        return t is JsonPrimitive && t.isString && (this["attrs"] == null || this["attrs"] is JsonObject)
    }

    private fun markFromElement(obj: JsonObject): PmMark {
        val extra = obj.filterKeys { it != "type" && it != "attrs" }
        return PmMark(
            type = (obj["type"] as JsonPrimitive).content,
            attrs = obj["attrs"] as JsonObject?,
            extra = extra.takeIf { it.isNotEmpty() }?.let(::JsonObject),
        )
    }

    private fun markToElement(mark: PmMark): JsonObject = buildJsonObject {
        put("type", JsonPrimitive(mark.type))
        mark.attrs?.let { put("attrs", it) }
        mark.extra?.forEach { (k, v) -> put(k, v) }
    }
}
