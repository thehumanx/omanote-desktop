package com.iambishistha.omanote.domain

/**
 * Port of src/app/canvas-day-items.ts and CanvasScreen.tsx's overdue and "days away"
 * memos: which artifacts belong to a canvas day. Checked by CanvasCorpusTest and
 * TodoBucketsTest. Pass live rows (the repositories' observeLive lists).
 */
data class DayData(
    val todos: List<Todo>,
    val notes: List<Note>,
    val bookmarks: List<Bookmark>,
    val events: List<EventEntry>,
    val pages: List<Page>,
    val files: List<SentFile> = emptyList(),
)

/**
 * Everything inside a page stays in that page: its todos and links are left out of lists and
 * counts outside it (Todos, Bookmarks, Tags, Insights, the calendar's dots), as the canvas and
 * search already do.
 */
fun DayData.outsidePages(): DayData = copy(todos = todos.filter { it.pageId == null }, bookmarks = bookmarks.filter { it.pageId == null })

/** A row of the day feed. `sortAt` is its creation time: the feed is what was created that day. */
sealed class FeedItem(val sortAt: Long) {
    abstract val id: String

    class TodoItem(val todo: Todo, sortAt: Long) : FeedItem(sortAt) { override val id get() = todo.id }
    class NoteItem(val note: Note, sortAt: Long) : FeedItem(sortAt) { override val id get() = note.id }
    class BookmarkItem(val bookmark: Bookmark, sortAt: Long) : FeedItem(sortAt) { override val id get() = bookmark.id }
    class EventItem(val event: EventEntry, sortAt: Long) : FeedItem(sortAt) { override val id get() = event.id }
    /** Files sent together: one card, on both devices. */
    class FileSendItem(val send: FileSend, sortAt: Long) : FeedItem(sortAt) { override val id get() = send.sendId }
    class PageItem(val page: Page, sortAt: Long) : FeedItem(sortAt) { override val id get() = page.id }
}

/** Files that went together, in the order they were picked. */
data class FileSend(val sendId: String, val files: List<SentFile>) {
    val createdAt: Long get() = files.minOf { it.createdAt }
    val dateKey: String get() = files.first().createdDateKey
}

/** The cards [files] make, oldest first. */
fun fileSends(files: List<SentFile>): List<FileSend> =
    files.filter { it.deletedAt == null }.groupBy { it.sendId }.map { (id, f) -> FileSend(id, f.sortedWith(compareBy({ it.createdAt }, { it.id }))) }.sortedBy { it.createdAt }

private fun visibleCanvasTodos(todos: List<Todo>, dateKey: String, todayKey: String, completionIndex: Map<String, Set<String>>): List<Todo> {
    val visible = mutableListOf<Todo>()
    for (todo in todos) {
        // A checklist item written inside a page lives there, not in the day feed too.
        if (todo.pageId != null) continue
        if (todo.recurrence != null) {
            // Series masters never render directly: each day gets a virtual occurrence, or,
            // on the day it was created before it starts, the series itself.
            val occurrence = getVirtualOccurrenceForDate(todo, completionIndex[todo.id], dateKey, todayKey)
            if (occurrence != null) visible += occurrence.todo else getSeriesStartPreview(todo, dateKey)?.let { visible += it }
            continue
        }
        if (todo.deletedAt == null && (todo.createdDateKey == dateKey || todo.dueDateKey == dateKey)) visible += todo
    }
    return visible
}

/** Every artifact belonging to `dateKey`, oldest first. Todos also belong to the day they're due. */
fun buildCanvasDayItems(
    data: DayData,
    dateKey: String,
    todayKey: String,
    completionIndex: Map<String, Set<String>> = buildRecurringCompletionIndex(data.todos),
): List<FeedItem> {
    val items = mutableListOf<FeedItem>()
    visibleCanvasTodos(data.todos, dateKey, todayKey, completionIndex).forEach { items += FeedItem.TodoItem(it, it.createdAt) }
    data.notes.filter { it.createdDateKey == dateKey }.forEach { items += FeedItem.NoteItem(it, it.createdAt) }
    data.bookmarks.filter { it.createdDateKey == dateKey && it.pageId == null }.forEach { items += FeedItem.BookmarkItem(it, it.createdAt) }
    data.events.filter { it.deletedAt == null && it.createdDateKey == dateKey }.forEach { items += FeedItem.EventItem(it, it.createdAt) }
    data.pages.filter { it.deletedAt == null && it.createdDateKey == dateKey }.forEach { items += FeedItem.PageItem(it, it.createdAt) }
    fileSends(data.files.filter { it.createdDateKey == dateKey }).forEach { items += FeedItem.FileSendItem(it, it.createdAt) }
    return items.sortedBy { it.sortAt }
}

/**
 * Open todos due before today; a series contributes at most its latest missed occurrence. Oldest due first.
 * A page's own todos stay in the page.
 */
fun overdueTodos(todos: List<Todo>, todayKey: String): List<Todo> {
    val index = buildRecurringCompletionIndex(todos)
    val overdue = mutableListOf<Todo>()
    for (todo in todos) {
        if (todo.pageId != null) continue
        if (todo.recurrence != null) {
            getOverdueOccurrence(todo, index[todo.id], todayKey)?.let { overdue += it.todo }
        } else if (todo.deletedAt == null && todo.status == "open" && todo.dueDateKey != null && todo.dueDateKey < todayKey) {
            overdue += todo
        }
    }
    return overdue.sortedBy { it.dueDateKey }
}

/** Days since the last day anything was created before today, or 0 when nothing was. */
fun daysAway(data: DayData, todayKey: String): Int {
    val keys = data.todos.map { it.createdDateKey } + data.notes.map { it.createdDateKey } + data.bookmarks.map { it.createdDateKey } + data.events.map { it.createdDateKey }
    val last = keys.filter { it < todayKey }.maxOrNull() ?: return 0
    return daysBetweenKeys(last, todayKey)
}
