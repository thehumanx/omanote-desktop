package com.iambishistha.omanote.ui.components

import com.iambishistha.omanote.data.page.PageEdit
import org.json.JSONObject
import java.io.File

/**
 * What was typed into a note or page and refused when saving (over the size limit, mostly), kept in a
 * file on this device until it's saved. Without it the text lived only in memory, and was gone when
 * Android ended the app. It comes back when the note or page is opened.
 */
class UnsavedText(private val dir: File) {
    /** [text] as typed, and the stored version it was typed over. */
    data class NoteText(val text: String, val basedOn: String)
    data class PageText(val edit: PageEdit, val basedOn: PageEdit)

    fun note(id: String): NoteText? = read(file(NOTE, id)) { NoteText(it.getString("text"), it.getString("basedOn")) }

    fun page(id: String): PageText? = read(file(PAGE, id)) { PageText(edit(it.getJSONObject("edit")), edit(it.getJSONObject("basedOn"))) }

    fun keepNote(id: String, note: NoteText) = write(file(NOTE, id), JSONObject().put("text", note.text).put("basedOn", note.basedOn))

    fun keepPage(id: String, page: PageText) = write(file(PAGE, id), JSONObject().put("edit", json(page.edit)).put("basedOn", json(page.basedOn)))

    fun dropNote(id: String) { file(NOTE, id).delete() }

    fun dropPage(id: String) { file(PAGE, id).delete() }

    /** Lets go of the text of notes and pages that are gone for good. */
    suspend fun prune(noteExists: suspend (String) -> Boolean, pageExists: suspend (String) -> Boolean) {
        for (f in dir.listFiles().orEmpty()) {
            val id = f.name.substringAfter('-').removeSuffix(".json")
            val wanted = if (f.name.startsWith("$NOTE-")) noteExists(id) else pageExists(id)
            if (!wanted) f.delete()
        }
    }

    private fun file(kind: String, id: String) = File(dir, "$kind-$id.json")

    private fun <T> read(file: File, parse: (JSONObject) -> T): T? = if (!file.exists()) null else runCatching { parse(JSONObject(file.readText())) }.getOrNull()

    /** Written whole, then moved into place. A full disk can refuse this too: the text is still in the editor. */
    private fun write(file: File, json: JSONObject) {
        runCatching {
            dir.mkdirs()
            val part = File(dir, "${file.name}.part")
            part.writeText(json.toString())
            if (!part.renameTo(file)) { file.delete(); part.renameTo(file) }
        }
    }

    private fun json(e: PageEdit) = JSONObject().put("doc", e.docJson).put("title", e.title).put("icon", e.icon).put("color", e.color)

    private fun edit(o: JSONObject): PageEdit {
        fun text(name: String) = if (o.isNull(name)) null else o.getString(name)
        return PageEdit(o.getString("doc"), text("title"), text("icon"), text("color"))
    }

    private companion object {
        const val NOTE = "note"
        const val PAGE = "page"
    }
}
