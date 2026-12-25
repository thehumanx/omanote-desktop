package com.iambishistha.omanote.data.calendar

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.domain.nextOccurrenceOnOrAfter

/**
 * "Tick meetings when they're over". Only for todos that came from Google, and once for each time a
 * meeting has: unticked, it stays open unless the meeting moves. It writes no event and no history.
 */
internal class MeetingTicker(private val db: OmanoteDb, private val repos: Repositories, private val clock: Clock) {
    /** The todos it ticked or moved on, and the ms until the next meeting ends. */
    suspend fun run(): Pair<Set<String>, Long?> = db.transaction {
        val now = clock.now()
        val touched = mutableSetOf<String>()
        var next: Long? = null
        for (link in db.calendar().all().map { it.row }) {
            if (!link.fromGoogle || link.deletedAt != null) continue
            val was = db.todos().get(link.itemId)?.row?.takeIf { it.deletedAt == null && it.status == "open" } ?: continue
            var todo = was
            var ticked = link
            while (todo.status == "open") {
                val end = endOf(todo, link, clock.zone) ?: break
                if (end > now) { next = minOf(next ?: end, end); break }
                val start = startOf(todo)
                val rule = todo.recurrence
                val following = rule?.let { nextOccurrenceOnOrAfter(it, addDaysToDateKey(todo.dueDateKey!!, 1)) }
                // Unticked by hand. (A series only moves on, so there's nothing in it to untick.)
                if (following == null && ticked.tickedFor == start) break
                todo = if (following != null) todo.copy(dueDateKey = following, reminderFiredAt = null) else todo.copy(status = "done", completedAt = now)
                ticked = ticked.copy(tickedFor = start, tickedAt = if (following == null) now else ticked.tickedAt)
            }
            if (todo == was) continue
            repos.todos.upsert(todo)
            repos.calendarLinks.upsert(ticked)
            touched += todo.id
        }
        touched to next?.let { it - now }
    }
}
