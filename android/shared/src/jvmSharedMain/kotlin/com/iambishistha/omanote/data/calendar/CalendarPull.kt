package com.iambishistha.omanote.data.calendar

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.RecurrenceRule
import com.iambishistha.omanote.domain.SentShape
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.linkId
import com.iambishistha.omanote.domain.nextOccurrenceOnOrAfter
import com.iambishistha.omanote.domain.occursOnDateKey
import com.iambishistha.omanote.domain.tickedItself
import com.iambishistha.omanote.domain.toDateKey
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

/** Google → omanote: events on the main calendar become todos, and their changes reach them. */
internal class CalendarPull(
    private val db: OmanoteDb,
    private val repos: Repositories,
    private val api: GoogleCalendarApi,
    private val todos: TodoActions,
    private val state: CalendarStateStore,
    private val clock: Clock,
) {
    private fun since() = clock.now() - 24 * 3_600_000L
    private fun today() = toDateKey(clock.now(), clock.zone)

    /** Reads what changed and applies it; the ids of the todos it touched. */
    suspend fun run(account: String): Set<String> {
        val touched = mutableSetOf<String>()
        val token = state.get().syncToken
        try {
            read(account, token, touched)
        } catch (e: CalendarTrouble.TokenExpired) {
            state.set(CalendarStateStore.TOKEN, null)
            read(account, null, touched)
        }
        return touched
    }

    private suspend fun read(account: String, token: String?, touched: MutableSet<String>) {
        val before = if (token == null) db.calendar().all().map { it.row }.filter { it.account == account && it.fromGoogle && it.deletedAt == null } else emptyList()
        val seen = mutableSetOf<String>()
        val from = Instant.ofEpochMilli(since()).toString()
        var page: String? = null
        for (n in 0 until MAX_PAGES) {
            val events = api.events(token, from, page)
            val zone = events.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: clock.zone
            for (event in events.items) {
                seen += event.id
                apply(account, event, zone)?.let { touched += it }
            }
            page = events.nextPageToken
            if (page == null) {
                // A fresh list leaves out what was deleted since the last one, so what it didn't mention is asked for by name.
                for (link in before) if (link.eventId !in seen && stillAhead(link)) {
                    val event = try { api.event(link.calendarId, link.eventId) } catch (_: CalendarTrouble.NotFound) { GoogleEvent(link.eventId, status = "cancelled") }
                    apply(account, event, zone)?.let { touched += it }
                }
                events.nextSyncToken?.let { state.set(CalendarStateStore.TOKEN, it) }
                return
            }
        }
    }

    private suspend fun stillAhead(link: CalendarLink): Boolean {
        val todo = db.todos().get(link.itemId)?.row ?: return false
        return todo.recurrence != null || (endOf(todo, link, clock.zone) ?: 0) > since()
    }

    /** What the event says, with the next date asked from Google when its pattern isn't one omanote has. */
    private suspend fun readEvent(event: GoogleEvent, zone: ZoneId): ReadEvent? {
        val title = event.summary?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null } ?: "(No title)"
        var time = readTime(event.start) ?: return null
        var rule: RecurrenceRule? = null
        var fixed = false
        if (!event.recurrence.isNullOrEmpty()) {
            // Google repeats it in the zone it was made in. When that's another day here, "every Monday" isn't Monday.
            val madeIn = event.start?.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
            val sameDay = event.start?.dateTime == null || runCatching { OffsetDateTime.parse(event.start.dateTime).atZoneSameInstant(madeIn).toLocalDate().toString() }.getOrNull() == time.first
            rule = if (sameDay) ruleFromGoogle(event.recurrence, time.first, madeIn)?.tidy() else null
            if (rule == null) {
                fixed = true
                time = api.instances("primary", event.id, Instant.ofEpochMilli(since()).toString())
                    .filter { it.status != "cancelled" }.mapNotNull { readTime(it.start) }.minByOrNull { it.first + it.second.orEmpty() } ?: return null
            }
        }
        val start = time.first + (time.second?.let { "T$it" } ?: "")
        return ReadEvent(event, SentShape(title, time.first, time.second, rule, notesOf(event, fixed)), start, minutesOf(event), zone, fixed, event.organizer?.self != false)
    }

    /** One event; the todo it touched, if any. */
    private suspend fun apply(account: String, event: GoogleEvent, zone: ZoneId): String? {
        // One changed day of a series is left as it was; what omanote wrote never comes back in.
        if (event.recurringEventId != null || event.madeByOmanote()) return null
        val known = db.calendar().byEvent(account, event.id)?.row
        if (known != null && known.deletedAt == null && known.googleUpdated == event.updated && event.updated != null) return null
        if (event.status == "cancelled" || event.ignored()) return if (known == null) null else gone(known, event)
        val read = readEvent(event, zone) ?: return null
        return db.transaction { write(account, read) }
    }

    private suspend fun gone(known: CalendarLink, event: GoogleEvent): String? = db.transaction {
        val link = db.calendar().get(known.id)?.row?.takeIf { it.deletedAt == null } ?: return@transaction null
        val todo = db.todos().get(link.itemId)?.row?.takeIf { it.deletedAt == null }
        if (todo != null) todos.softDelete(todo, clock.now())
        repos.calendarLinks.upsert(link.copy(googleUpdated = event.updated, deletedAt = clock.now()))
        todo?.id
    }

    private suspend fun write(account: String, read: ReadEvent): String? {
        val now = clock.now()
        val link = db.calendar().byEvent(account, read.event.id)?.row
        val id = link?.itemId ?: importedTodoId(account, read.event.id)
        val todo = db.todos().get(id)?.row
        // Deleted here on purpose: only a later change in Google brings it back.
        if (todo?.deletedAt != null && (link?.deletedAt == null || read.updated <= todo.deletedAt)) return null
        val fresh = (link ?: CalendarLink(linkId(id, account), "todo", id, account, "primary", read.event.id, fromGoogle = true, sent = read.shape)).copy(
            owned = read.owned, timeFixed = read.timeFixed, sent = read.shape, googleUpdated = read.event.updated,
            start = read.start, minutes = read.minutes, zone = read.zone.id, deletedAt = null,
        )
        if (todo == null || todo.deletedAt != null) {
            if (db.sync().tombstone("todos", id) != null) return null
            // Google also mentions changes to what's long over.
            val rule = read.shape.rule
            val due = dueOf(read.shape, null) ?: return null
            val draft = Todo(
                id = id, title = read.shape.title, notes = read.shape.notes, dueDateKey = due, dueTime = read.shape.time, recurrence = rule,
                createdAt = todo?.createdAt ?: now, createdDateKey = due, folderId = todo?.folderId, folderName = todo?.folderName,
            )
            if (rule == null && (endOf(draft, fresh, clock.zone) ?: 0) <= since()) return null
            val folder = if (draft.folderId == null) todos.resolveFolder(null, IMPORT_FOLDER) else null
            repos.todos.upsert(if (folder == null) draft else draft.copy(folderId = folder.id, folderName = folder.name))
            repos.calendarLinks.upsert(fresh.copy(tickedFor = null, tickedAt = null))
            return id
        }
        if (link == null) { repos.calendarLinks.upsert(fresh); return null }

        // Field by field: what Google changed comes in, unless you changed the same thing here later.
        val base = link.sent; val local = shapeOf(todo); val incoming = read.shape
        val mine = todo.updatedAt > read.updated
        val titleIn = incoming.title != base.title && !(mine && local.title != base.title)
        val moved = read.start != link.start || incoming.rule != base.rule
        val timeIn = moved && !(mine && (local.date != base.date || local.time != base.time || local.rule != base.rule))
        val notesIn = incoming.notes != base.notes && !(mine && todo.notes != base.notes)
        var next = todo
        if (titleIn) next = next.copy(title = incoming.title)
        if (notesIn) next = next.copy(notes = incoming.notes)
        if (timeIn) {
            val due = dueOf(incoming, todo.takeIf { incoming.rule == base.rule }) ?: todo.dueDateKey
            next = next.copy(
                dueDateKey = due, dueTime = incoming.time, recurrence = incoming.rule, reminderFiredAt = null,
                createdDateKey = if (todo.createdDateKey == todo.dueDateKey && due != null) due else todo.createdDateKey,
            )
            // It ticked itself, then the meeting moved: it's ahead of you again.
            if (todo.tickedItself(link) && (endOf(next, fresh, clock.zone) ?: 0) > now) next = next.copy(status = "open", completedAt = null)
        }
        // Not moved in Google: what this device last sent, or a snoozed time, still stands.
        repos.calendarLinks.upsert(if (moved) fresh else fresh.copy(sent = incoming.copy(date = base.date, time = base.time, rule = base.rule)))
        if (next == todo) return null
        repos.todos.upsert(next)
        return id
    }

    /** The day it's due: its own, or a series' next from today. [current] keeps a series where it had got to. */
    private fun dueOf(shape: SentShape, current: Todo?): String? {
        val rule = shape.rule ?: return shape.date
        current?.dueDateKey?.let { if (occursOnDateKey(rule, it)) return it }
        return nextOccurrenceOnOrAfter(rule, today())
    }

    private companion object { const val MAX_PAGES = 40 }
}
