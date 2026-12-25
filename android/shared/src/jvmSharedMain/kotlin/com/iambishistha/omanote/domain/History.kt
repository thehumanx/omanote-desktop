package com.iambishistha.omanote.domain

/** Days with at least one live artifact; with `pagesOnly`, days with a page. */
fun datesWithContent(live: DayData, pagesOnly: Boolean): Set<String> {
    if (pagesOnly) return live.pages.filter { it.deletedAt == null }.map { it.createdDateKey }.toSet()
    return (live.todos.filter { it.deletedAt == null }.map { it.createdDateKey } + live.notes.filter { it.deletedAt == null }.map { it.createdDateKey } +
        live.bookmarks.filter { it.deletedAt == null }.map { it.createdDateKey } + live.events.filter { it.deletedAt == null }.map { it.createdDateKey } +
        live.pages.filter { it.deletedAt == null }.map { it.createdDateKey } + fileSends(live.files).map { it.dateKey }).toSet()
}

/** How many live artifacts each day has (the day jump's shading). */
fun contentCountsByDay(all: DayData): Map<String, Int> = all.outsidePages().let { live ->
    (live.todos.filter { it.deletedAt == null }.map { it.createdDateKey } + live.notes.filter { it.deletedAt == null }.map { it.createdDateKey } +
        live.bookmarks.filter { it.deletedAt == null }.map { it.createdDateKey } + live.events.filter { it.deletedAt == null }.map { it.createdDateKey } +
        live.pages.filter { it.deletedAt == null }.map { it.createdDateKey } + fileSends(live.files).map { it.dateKey }).filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
}
