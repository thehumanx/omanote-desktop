package com.iambishistha.omanote.domain

import java.time.ZoneId

/**
 * The Todos screen's sections, ported from TodosScreen.tsx (activeBuckets / doneGroups and
 * the stack entries built from them) and src/lib/folder-keys.ts. Checked by CanvasCorpusTest.
 */
sealed interface StackEntry {
    data class Section(val key: String, val title: String, val items: List<Todo>) : StackEntry
    data object TodayEmpty : StackEntry
}

/**
 * Active tab: overdue groups (most overdue last, as the web's reverse-chronological order),
 * then today, then later groups soonest first. A series is bucketed by `getSeriesListBucket`.
 */
fun activeStack(folderTodos: List<Todo>, now: Long, zone: ZoneId): List<StackEntry> {
    val todayKey = toDateKey(now, zone)
    val pending = folderTodos.filter { it.status == "open" }.sortedByDescending { it.createdAt }
    val overdue = LinkedHashMap<String, MutableList<Todo>>()
    val later = LinkedHashMap<String, MutableList<Todo>>()
    val today = mutableListOf<Todo>()
    for (todo in pending) {
        val seriesBucket = if (todo.recurrence != null) getSeriesListBucket(todo, now, zone) else null
        val dateKey = todo.dueDateKey ?: todo.createdDateKey
        val isOverdue = if (seriesBucket != null) seriesBucket == TodoListBucket.OVERDUE else todo.dueDateKey != null && todo.dueDateKey < todayKey
        val isToday = if (seriesBucket != null) seriesBucket == TodoListBucket.TODAY else todo.dueDateKey == todayKey
        when {
            isOverdue -> overdue.getOrPut(dateKey) { mutableListOf() } += todo
            isToday -> today += todo
            else -> later.getOrPut(dateKey) { mutableListOf() } += todo
        }
    }
    val entries = mutableListOf<StackEntry>()
    overdue.entries.sortedByDescending { it.key }.forEach { (key, items) ->
        entries += StackEntry.Section("overdue-$key", formatOverdueGroupHeading(key, now, zone), items.sortedByDescending { it.createdAt })
    }
    entries += if (today.isNotEmpty()) StackEntry.Section("today", "Today", today.sortedByDescending { it.createdAt }) else StackEntry.TodayEmpty
    later.entries.sortedBy { it.key }.forEach { (key, items) ->
        entries += StackEntry.Section("later-$key", formatRelativeGroupHeading(key, now, zone), items.sortedByDescending { it.createdAt })
    }
    return entries
}

/** Done tab: grouped by day, newest first. A closed series is hidden: its last completion already shows. */
fun doneStack(folderTodos: List<Todo>, now: Long, zone: ZoneId): List<StackEntry> {
    val groups = LinkedHashMap<String, MutableList<Todo>>()
    for (todo in folderTodos) {
        if (todo.status != "done" || isClosedSeriesMaster(todo)) continue
        groups.getOrPut(todo.dueDateKey ?: todo.createdDateKey) { mutableListOf() } += todo
    }
    return groups.entries.sortedByDescending { it.key }.map { (key, items) ->
        StackEntry.Section("done-$key", formatRelativeGroupHeading(key, now, zone), items.sortedByDescending { it.completedAt ?: it.updatedAt })
    }
}

/** `makeTodoFolderKey`: a todo's folder, falling back to "Others" (or the first folder) when its own is gone. */
fun todoFolderKey(folders: List<TodoFolder>): (Todo) -> String? {
    val ids = folders.map { it.id }.toSet()
    val fallback = folders.firstOrNull { it.name.lowercase() == "others" }?.id ?: folders.firstOrNull()?.id
    return { todo -> if (todo.folderId != null && todo.folderId in ids) todo.folderId else fallback }
}
