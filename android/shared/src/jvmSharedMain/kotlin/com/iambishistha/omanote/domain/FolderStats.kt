package com.iambishistha.omanote.domain

import java.time.ZoneId

/**
 * Port of the todo half of src/lib/folder-stats.ts: every per-folder number on the Todos
 * screen (gallery cards, counts, sort). Notes and bookmarks get theirs in plans 5 and 6.
 * Checked against the TypeScript by HelpersCorpusTest.
 */
data class FolderStat<T>(var count: Int, var lastUpdated: Long, val items: MutableList<T>)

fun <T> buildFolderStats(items: List<T>, keyOf: (T) -> String?, updatedAtOf: (T) -> Long, deletedAtOf: (T) -> Long?): LinkedHashMap<String, FolderStat<T>> {
    val stats = LinkedHashMap<String, FolderStat<T>>()
    for (item in items) {
        if (deletedAtOf(item) != null && deletedAtOf(item) != 0L) continue
        val key = keyOf(item) ?: continue
        val updatedAt = updatedAtOf(item)
        val stat = stats[key]
        if (stat != null) {
            stat.count += 1
            stat.lastUpdated = maxOf(stat.lastUpdated, updatedAt)
            stat.items += item
        } else {
            stats[key] = FolderStat(1, updatedAt, mutableListOf(item))
        }
    }
    return stats
}

/** Newest item edit in the folder, never older than the folder itself. */
fun folderLastUpdated(stat: FolderStat<*>?, folderCreatedAt: Long): Long = maxOf(stat?.lastUpdated ?: 0L, folderCreatedAt)

private fun Todo.isDeleted() = deletedAt != null && deletedAt != 0L

/**
 * Done/total for a folder's progress bar. A recurring series counts once, as done when
 * today's occurrence has a live completion; clones never count on their own.
 */
fun todoFolderProgress(items: List<Todo>, todayKey: String): Pair<Int, Int> {
    val completions = buildRecurringCompletionIndex(items)
    var done = 0
    var total = 0
    for (todo in items) {
        if (todo.isDeleted() || isRecurringCompletion(todo)) continue
        if (isRecurringMaster(todo)) {
            if (isClosedSeriesMaster(todo)) continue
            if (!occursOnDateKey(todo.recurrence!!, todayKey)) continue
            total += 1
            if (completions[todo.id]?.contains(todayKey) == true) done += 1
            continue
        }
        total += 1
        if (todo.status == "done") done += 1
    }
    return done to total
}

private val BUCKET_RANK = mapOf("overdue" to 0, "today" to 1, "upcoming" to 2, "undated" to 3, "done" to 4)

fun todoPreviewBucket(todo: Todo, todayKey: String): String {
    if (todo.status == "done") return "done"
    val due = todo.dueDateKey ?: return "undated"
    // An untimed series is never overdue (each period brings a fresh occurrence); a timed one is.
    if (isRecurringMaster(todo) && due < todayKey) return if (todo.dueTime != null) "overdue" else "today"
    if (due < todayKey) return "overdue"
    if (due == todayKey) return "today"
    return "upcoming"
}

/**
 * Rows for a todo folder card: pending first (overdue, today, upcoming, undated);
 * completed only when nothing is pending. `frozen` keeps a row toggled during this visit
 * in its old place.
 */
fun todoPreviewOrder(items: List<Todo>, todayKey: String, frozen: Map<String, Todo> = emptyMap()): List<Todo> {
    val rows = items.filter { todo ->
        when {
            todo.isDeleted() -> false
            isRecurringCompletion(todo) && todo.id !in frozen -> false
            isClosedSeriesMaster(todo) && todo.id !in frozen -> false
            else -> true
        }
    }
    val view = { todo: Todo -> frozen[todo.id] ?: todo }
    val pendingExists = rows.any { todoPreviewBucket(view(it), todayKey) != "done" }
    val visible = if (pendingExists) rows.filter { todoPreviewBucket(view(it), todayKey) != "done" } else rows
    return visible.sortedWith { left, right ->
        val a = view(left)
        val b = view(right)
        val bucketDiff = BUCKET_RANK.getValue(todoPreviewBucket(a, todayKey)) - BUCKET_RANK.getValue(todoPreviewBucket(b, todayKey))
        when {
            bucketDiff != 0 -> bucketDiff
            a.status == "done" -> (b.completedAt ?: b.updatedAt).compareTo(a.completedAt ?: a.updatedAt)
            a.dueDateKey != null && b.dueDateKey != null && a.dueDateKey != b.dueDateKey -> if (a.dueDateKey < b.dueDateKey) -1 else 1
            else -> b.createdAt.compareTo(a.createdAt)
        }
    }
}

fun formatFolderUpdated(timestamp: Long, now: Long, zone: ZoneId): String = "Updated ${formatRelativeEditedAt(timestamp, now, zone)}"

fun formatCount(count: Int, singular: String, plural: String): String =
    "${"%,d".format(java.util.Locale.US, count)} ${if (count == 1) singular else plural}"
