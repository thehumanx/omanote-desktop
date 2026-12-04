package com.iambishistha.omanote.domain

/** Port of packages/shared/src/note-folder-utils.ts. */
const val UNCATEGORIZED_FOLDER_LABEL = "Uncategorized"

fun normalizeNoteFolderName(value: String) = value.trim().lowercase()

fun isUncategorizedFolderName(value: String) = normalizeNoteFolderName(value) == normalizeNoteFolderName(UNCATEGORIZED_FOLDER_LABEL)

fun resolveNoteFolderByName(folders: List<NoteFolder>, value: String): NoteFolder? {
    val normalized = normalizeNoteFolderName(value)
    if (normalized.isEmpty() || isUncategorizedFolderName(value)) return null
    return folders.firstOrNull { normalizeNoteFolderName(it.name) == normalized }
}

fun hasMeaningfulNoteInput(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.isNotEmpty() && trimmed != "/"
}

/**
 * Old notes stored one line per paragraph with single newlines; the editor reads a single
 * newline as a soft break, so those become paragraph breaks (note-body-migration.ts).
 */
fun normalizeLegacyNoteBodyForTiptap(body: String): String {
    val normalized = body.replace(Regex("\r\n?"), "\n")
    if ('\n' !in normalized) return normalized
    if ("\n\n" in normalized) return normalized
    if ("\\\n" in normalized) return normalized
    if (Regex("(^|\n)[$JS_SPACE]*(?:[-*+][$JS_SPACE]+|\\d+\\.[$JS_SPACE]+)").containsMatchIn(normalized)) return normalized
    return normalized.split("\n").joinToString("\n\n")
}

/** A lowercased, trimmed query once it's at least 3 characters, otherwise null (search-match.ts). */
fun normalizeSearchQuery(raw: String): String? = raw.trim().lowercase().takeIf { it.length >= 3 }

/** Case-insensitive substring match against any of the fields (search-match.ts). */
fun matchesQuery(query: String, vararg values: String?): Boolean = values.any { it?.lowercase()?.contains(query) == true }
