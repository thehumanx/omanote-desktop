package com.iambishistha.omanote.domain

import java.time.ZoneId

/** Port of page/CanvasContinueWriting.tsx's selection and card line. */
const val CONTINUE_WRITING_LIMIT = 3

/** Every pinned page plus the 3 most recently edited unpinned ones; never hidden ones, and unpinned pages created today show in the day feed instead. */
fun selectContinueWritingPages(pages: List<Page>, todayKey: String): List<Page> {
    val eligible = pages
        .filter { it.deletedAt == null && it.hidden != true && (it.pinned == true || it.createdDateKey != todayKey) }
        .sortedByDescending { it.updatedAt }
    val merged = LinkedHashMap<String, Page>()
    for (page in eligible) if (page.pinned == true) merged[page.id] = page
    for (page in eligible.filter { it.pinned != true }.take(CONTINUE_WRITING_LIMIT)) merged[page.id] = page
    return merged.values.sortedByDescending { it.updatedAt }
}

/** PageCardMeta: when it was edited and what it holds, instead of a snippet. */
fun pageCardMeta(page: Page, now: Long, zone: ZoneId): String {
    val s = pageDocStats(page.docJson)
    return listOfNotNull(
        formatRelativeEditedAt(page.updatedAt, now, zone),
        "${s.words} ${if (s.words == 1) "word" else "words"}",
        s.todos.takeIf { it > 0 }?.let { "$it ${if (it == 1) "todo" else "todos"}" },
        s.links.takeIf { it > 0 }?.let { "$it ${if (it == 1) "link" else "links"}" },
        s.images.takeIf { it > 0 }?.let { "$it ${if (it == 1) "image" else "images"}" },
    ).joinToString(" · ")
}
