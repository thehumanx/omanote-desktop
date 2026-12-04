package com.iambishistha.omanote.data.io

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** A page or note body pulled out of a web export. */
data class ExportDoc(val kind: Kind, val title: String?, val body: String) {
    enum class Kind { PAGE, NOTE }
}

/** Minimal reader of the web app's v1 export (`src/components/ExportDataModal.tsx`): pages and notes only. */
object ExportV1 {
    fun read(json: String): List<ExportDoc> {
        val root = Json.parseToJsonElement(json).jsonObject
        fun section(name: String) = (root[name] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

        val pages = section("pages").mapNotNull { p -> p.str("docJson")?.let { ExportDoc(ExportDoc.Kind.PAGE, p.str("title"), it) } }
        val notes = section("notes").mapNotNull { n -> n.str("body")?.let { ExportDoc(ExportDoc.Kind.NOTE, n.str("title"), it) } }
        return pages + notes
    }
}
