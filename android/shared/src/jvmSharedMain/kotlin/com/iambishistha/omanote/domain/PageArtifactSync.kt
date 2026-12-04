package com.iambishistha.omanote.domain

/**
 * Port of src/lib/page-artifact-sync.ts: a page's checklist and link blocks against their real
 * todo and bookmark rows. The document owns the text, the row owns the status, and a delete in
 * either place removes both. `materialized` holds the keys this editing session has seen backed
 * by a live row: only those can be read as "deleted elsewhere", so opening a page never wipes it.
 */
data class TodoBlockRef(val todoKey: String?, val text: String)

data class BookmarkBlockRef(val bookmarkKey: String?, val url: String)

data class KeyedText(val key: String, val text: String)

data class TodoBlockDiff(val create: List<KeyedText>, val update: List<KeyedText>, val remove: List<String>)

data class BookmarkBlockDiff(val create: List<KeyedText>, val remove: List<String>)

fun diffTodoBlocks(blocks: List<TodoBlockRef>, todosByClientKey: Map<String, Todo>, materialized: Set<String>, newKey: () -> String): TodoBlockDiff {
    val create = mutableListOf<KeyedText>()
    val update = mutableListOf<KeyedText>()
    val seen = mutableSetOf<String>()
    for (block in blocks) {
        val text = block.text.trim()
        if (block.todoKey == null) {
            if (text.isEmpty()) continue
            create += KeyedText(newKey(), text)
            continue
        }
        seen += block.todoKey
        val todo = todosByClientKey[block.todoKey] ?: continue
        if (todo.title != text && text.isNotEmpty()) update += KeyedText(block.todoKey, text)
    }
    val remove = materialized.filter { it !in seen && todosByClientKey.containsKey(it) }
    return TodoBlockDiff(create, update, remove)
}

fun findOrphanedTodoKeys(blocks: List<TodoBlockRef>, todosByClientKey: Map<String, Todo>, materialized: Set<String>): List<String> =
    blocks.mapNotNull { block ->
        val key = block.todoKey ?: return@mapNotNull null
        if (key !in materialized) return@mapNotNull null
        val todo = todosByClientKey[key]
        if (todo == null || todo.deletedAt != null) key else null
    }

fun diffBookmarkBlocks(blocks: List<BookmarkBlockRef>, bookmarksByClientKey: Map<String, Bookmark>, materialized: Set<String>, newKey: () -> String): BookmarkBlockDiff {
    val create = mutableListOf<KeyedText>()
    val seen = mutableSetOf<String>()
    for (block in blocks) {
        if (block.bookmarkKey == null) {
            if (block.url.isBlank()) continue
            create += KeyedText(newKey(), block.url)
            continue
        }
        seen += block.bookmarkKey
    }
    val remove = materialized.filter { it !in seen && bookmarksByClientKey.containsKey(it) }
    return BookmarkBlockDiff(create, remove)
}

/** Keys now backed by a live row: the next value of `materialized`. */
fun nextMaterializedKeys(blocks: List<TodoBlockRef>, todosByClientKey: Map<String, Todo>, materialized: Set<String>): Set<String> {
    val next = LinkedHashSet(materialized)
    for (block in blocks) {
        val key = block.todoKey ?: continue
        val todo = todosByClientKey[key]
        if (todo != null && todo.deletedAt == null) next += key
    }
    return next
}
