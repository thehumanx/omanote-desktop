package com.iambishistha.omanote.domain

/** Port of CanvasDayArtifacts.tsx's resolveFolder and groupDayItems. */
data class FolderTarget(val kind: String, val folderKey: String)

sealed interface DayGroup {
    val sortAt: Long

    data class Folder(val folderKey: String, val label: String, val icon: String?, val color: String?, val target: FolderTarget?, val items: List<FeedItem>, override val sortAt: Long) : DayGroup

    data class PageRun(val items: List<FeedItem.PageItem>, override val sortAt: Long) : DayGroup

    data class Single(val item: FeedItem, override val sortAt: Long) : DayGroup
}

private data class ResolvedFolder(val key: String, val label: String, val icon: String?, val color: String?, val target: FolderTarget?)

private fun resolveFolder(item: FeedItem, noteFolders: List<NoteFolder>, todoFolders: List<TodoFolder>, categoryById: Map<String, BookmarkCategory>): ResolvedFolder? = when (item) {
    is FeedItem.TodoItem -> {
        val folderId = item.todo.folderId
        val current = folderId?.let { id -> todoFolders.firstOrNull { it.id == id } }
        val label = current?.name ?: item.todo.folderName?.trim() ?: "Others"
        ResolvedFolder("todo:${folderId ?: label.lowercase()}", label, current?.icon, current?.color, folderId?.let { FolderTarget("todo", it) })
    }
    is FeedItem.NoteItem -> {
        val folderId = item.note.folderId
        val current = folderId?.let { id -> noteFolders.firstOrNull { it.id == id } }
        val label = current?.name ?: item.note.folderName?.trim() ?: UNCATEGORIZED_FOLDER_LABEL
        ResolvedFolder("note:${folderId ?: label.lowercase()}", label, current?.icon, current?.color, FolderTarget("note", label))
    }
    is FeedItem.BookmarkItem -> {
        val categoryId = item.bookmark.categoryId
        val current = categoryById[categoryId]
        val label = current?.name?.trim()?.takeIf { it.isNotEmpty() } ?: UNCATEGORIZED_FOLDER_LABEL
        ResolvedFolder("bookmark:${categoryId.ifEmpty { label.lowercase() }}", label, current?.icon, current?.color, categoryId.takeIf { it.isNotEmpty() }?.let { FolderTarget("bookmark", it) })
    }
    else -> null
}

/** The day's feed as folder groups, runs of pages and loose rows; a group sorts by its newest member. */
fun groupDayItems(items: List<FeedItem>, noteFolders: List<NoteFolder>, todoFolders: List<TodoFolder>, categoryById: Map<String, BookmarkCategory>): List<DayGroup> {
    class FolderAcc(val key: String, var label: String, var icon: String?, var color: String?, var target: FolderTarget?, val items: MutableList<FeedItem>, var sortAt: Long)
    class RunAcc(val items: MutableList<FeedItem.PageItem>, var sortAt: Long)
    val order = mutableListOf<Any>()
    val byKey = mutableMapOf<String, FolderAcc>()
    var openRun: RunAcc? = null
    for (item in items) {
        val folder = resolveFolder(item, noteFolders, todoFolders, categoryById)
        if (folder != null) {
            val existing = byKey[folder.key]
            if (existing != null) {
                existing.items += item
                existing.sortAt = maxOf(existing.sortAt, item.sortAt)
                existing.label = folder.label
                existing.icon = folder.icon
                existing.color = folder.color
                existing.target = folder.target
            } else {
                val acc = FolderAcc(folder.key, folder.label, folder.icon, folder.color, folder.target, mutableListOf(item), item.sortAt)
                byKey[folder.key] = acc
                order += acc
            }
            continue
        }
        if (item is FeedItem.PageItem) {
            val run = openRun
            if (run != null) {
                run.items += item
                run.sortAt = maxOf(run.sortAt, item.sortAt)
            } else {
                openRun = RunAcc(mutableListOf(item), item.sortAt).also { order += it }
            }
            continue
        }
        openRun = null
        order += DayGroup.Single(item, item.sortAt)
    }
    return order.map {
        when (it) {
            is FolderAcc -> DayGroup.Folder(it.key, it.label, it.icon, it.color, it.target, it.items.toList(), it.sortAt)
            is RunAcc -> DayGroup.PageRun(it.items.toList(), it.sortAt)
            else -> it as DayGroup
        }
    }.sortedBy { it.sortAt }
}
