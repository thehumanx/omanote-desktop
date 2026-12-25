package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.Page
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** What a copy is called when the device its text came from isn't known. */
const val ANOTHER_DEVICE = "another device"

private fun copyTitle(title: String?, device: String) = "${title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled"} (conflict from $device)"

/** This version as a new note beside the one that won, titled with where it came from. */
fun Note.asConflictCopy(id: String, device: String) = copy(id = id, clientKey = null, title = copyTitle(title ?: body.lineSequence().firstOrNull(), device))

/**
 * This version as a new page beside the one that won. Its checklist lines and links let go of their
 * todos and bookmarks, which are the other page's: deleting a line here deleted it there too. They
 * get their own the first time the copy is saved.
 */
fun Page.asConflictCopy(id: String, device: String) = copy(id = id, clientKey = null, title = copyTitle(title, device), pinned = false, docJson = withoutKeys(docJson))

private fun withoutKeys(docJson: String): String =
    if ("todoKey" !in docJson && "bookmarkKey" !in docJson) docJson
    else runCatching { withoutKeys(Json.parseToJsonElement(docJson)).toString() }.getOrDefault(docJson)

private fun withoutKeys(e: JsonElement): JsonElement = when (e) {
    is JsonObject -> JsonObject(e.mapValues { (k, v) -> if (k == "todoKey" || k == "bookmarkKey") JsonNull else withoutKeys(v) })
    is JsonArray -> JsonArray(e.map(::withoutKeys))
    else -> e
}
