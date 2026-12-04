package com.iambishistha.omanote.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The image keys pages reference: unique, first-seen order, nested nodes included (the web's collectImageKeys). */
fun collectImageKeys(docJsons: List<String>): List<String> {
    val keys = LinkedHashSet<String>()
    fun walk(node: JsonElement) {
        val o = node as? JsonObject ?: return
        if ((o["type"] as? JsonPrimitive)?.content == "pageImage") {
            val key = ((o["attrs"] as? JsonObject)?.get("objectKey") as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (!key.isNullOrEmpty()) keys += key
        }
        (o["content"] as? JsonArray)?.forEach(::walk)
    }
    for (doc in docJsons) runCatching { Json.parseToJsonElement(doc) }.getOrNull()?.let(::walk)
    return keys.toList()
}
