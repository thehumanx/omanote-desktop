package com.iambishistha.omanote.data.calendar

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.EventEntry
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

/**
 * Google → omanote: events on the main calendar become todos, and their changes reach them. What omanote
 * put in its own calendar follows too: changed, moved or deleted there, so is its todo or event here.
 */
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
        moveOn(account, touched)
        omanote(account, touched)
        return touched
    }

    /** Meetings of a series omanote can't repeat that have no later date, by event and start: not asked for again. */
    private val lastOnes = mutableSetOf<String>()

    /** A series omanote can't repeat is here one date at a time: once that one is over and done, its next. */
    private suspend fun moveOn(account: String, touched: MutableSet<String>) {
        for (link in db.calendar().all().map { it.row }) {
            if (link.account != account || !link.fromGoogle || !link.timeFixed || link.deletedAt != null || (endOf(link, clock.zone) ?: continue) > clock.now()) continue
            val key = "${link.eventId}|${link.start}"
            if (key in lastOnes || db.todos().get(link.itemId)?.row?.let { it.status == "done" && it.deletedAt == null } != true) continue
            val event = try { api.event(link.calendarId, link.eventId) } catch (_: CalendarTrouble.NotFound) { continue }
            if (event.status == "cancelled" || event.updated != link.googleUpdated) continue
            val zone = link.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: clock.zone
            val next = readEvent(event, zone, from = clock.now())
            if (next == null || !next.timeFixed || next.start <= link.start.orEmpty()) lastOnes += key
            else db.transaction { write(account, next, movesOn = true) }?.let { touched += it }
        }
    }

    private suspend fun read(account: String, token: String?, touched: MutableSet<String>) {
        val before = if (token == null) db.calendar().all().map { it.row }.filter { it.account == account && it.fromGoogle && it.deletedAt == null } else emptyList()
        val seen = mutableSetOf<String>()
        val from = Instant.ofEpochMilli(since()).toString()
        var page: String? = null
        for (n in 0 until MAX_PAGES) {
            val events = api.events("primary", token, from, page)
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
    private suspend fun readEvent(event: GoogleEvent, zone: ZoneId, from: Long = since()): ReadEvent? {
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
                time = api.instances("primary", event.id, Instant.ofEpochMilli(from).toString())
                    .filter { it.status != "cancelled" }.mapNotNull { readTime(it.start) }.minByOrNull { it.first + it.second.orEmpty() } ?: return null
            }
        }
        val start = time.first + (time.second?.let { "T$it" } ?: "")
        return ReadEvent(event, SentShape(title, time.first, time.second, rule, notesOf(event, fixed)), start, minutesOf(event), zone, fixed, event.organizer?.self != false)
    }

    /** One event; the todo it touched, if any. */
    private suspend fun apply(account: String, event: GoogleEvent, zone: ZoneId): String? {
        // One changed day of a series is left as it was; what omanote wrote never comes back in as another todo.
        if (event.recurringEventId != null) return null
        val known = db.calendar().byEvent(account, event.id)?.row
        if (known != null && !known.fromGoogle) return if (known.calendarId == "primary") applyOwn(account, event, zone) else null
        if (event.madeByOmanote()) return null
        if (known != null && known.deletedAt == null && known.googleUpdated == event.updated && event.updated != null) return null
        if (event.status == "cancelled" || event.ignored()) return if (known == null) null else gone(known, event)
        var read = readEvent(event, zone) ?: return null
        // Its todo has gone past that date already ([moveOn]): what's still to come is asked for instead.
        if (known != null && known.deletedAt == null && known.timeFixed && read.timeFixed && read.start < known.start.orEmpty()) read = readEvent(event, zone, from = clock.now()) ?: read
        return db.transaction { write(account, read) }
    }

    private suspend fun gone(known: CalendarLink, event: GoogleEvent): String? = db.transaction {
        val link = db.calendar().get(known.id)?.row?.takeIf { it.deletedAt == null } ?: return@transaction null
        val todo = db.todos().get(link.itemId)?.row?.takeIf { it.deletedAt == null }
        if (todo != null) todos.softDelete(todo, clock.now())
        repos.calendarLinks.upsert(link.copy(googleUpdated = event.updated, deletedAt = clock.now()))
        todo?.id
    }

    /** [movesOn]: nothing changed in Google, but the todo goes on to the series' next date ([moveOn]). */
    private suspend fun write(account: String, read: ReadEvent, movesOn: Boolean = false): String? {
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
        val timeIn = movesOn || moved && !(mine && (local.date != base.date || local.time != base.time || local.rule != base.rule))
        val notesIn = incoming.notes != base.notes && !(mine && todo.notes != base.notes)
        var next = todo
        if (titleIn) next = next.copy(title = incoming.title)
        if (notesIn) next = next.copy(notes = incoming.notes)
        if (timeIn) {
            val due = dueOf(incoming, todo.takeIf { incoming.rule == base.rule || incoming.rule?.untilDateKey != null }) ?: todo.dueDateKey
            if (nothingLeft(incoming.rule, due)) {
                todos.softDelete(todo, now)
                repos.calendarLinks.upsert(fresh.copy(deletedAt = now))
                return id
            }
            next = next.copy(
                dueDateKey = due, dueTime = incoming.time, recurrence = incoming.rule, reminderFiredAt = null,
                createdDateKey = if (todo.createdDateKey == todo.dueDateKey && due != null) due else todo.createdDateKey,
            )
            // It ticked itself, then the meeting moved: it's ahead of you again.
            if (movesOn) {
                next = next.copy(status = "open", completedAt = null)
                // The day it was ticked stays in Events, on its own: the next tick would write over it.
                db.events().bySourceTodo(id)?.row?.takeIf { it.deletedAt == null }?.let { repos.events.upsert(it.copy(sourceTodoId = null)) }
            }
            if (todo.tickedItself(link) && (endOf(next, fresh, clock.zone) ?: 0) > now) next = next.copy(status = "open", completedAt = null)
        }
        // Not moved in Google: what this device last sent, or a snoozed time, still stands.
        repos.calendarLinks.upsert(if (moved) fresh else fresh.copy(sent = incoming.copy(date = base.date, time = base.time, rule = base.rule)))
        if (next == todo) return null
        repos.todos.upsert(next)
        return id
    }

    /** "This and following" went in Google and the series had got past what's left of it: nothing of it is still to come. */
    private fun nothingLeft(rule: RecurrenceRule?, due: String?) = rule != null && due != null && !occursOnDateKey(rule, due)

    // ---- what omanote put there

    /** Starts watching the omanote calendar once there is one: only what changes from here on comes in. */
    suspend fun watchOmanote() {
        val now = state.get()
        val calendar = now.omanoteCalendar ?: return
        if (tokenFor(calendar, now) == null) changes(calendar, null)
    }

    private fun tokenFor(calendar: String, now: CalendarSettings) = now.omanoteToken?.takeIf { it.substringBefore('|') == calendar }?.substringAfter('|')

    /** Every event of [calendar] that changed since [token], with its zone; the next token is kept. */
    private suspend fun changes(calendar: String, token: String?, then: suspend (List<GoogleEvent>, ZoneId) -> Unit = { _, _ -> }) {
        val from = Instant.ofEpochMilli(since()).toString()
        val events = mutableListOf<GoogleEvent>()
        var page: String? = null
        for (n in 0 until MAX_PAGES) {
            val read = api.events(calendar, token, from, page)
            events += read.items
            page = read.nextPageToken ?: run {
                then(events, read.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: clock.zone)
                read.nextSyncToken?.let { state.set(CalendarStateStore.OMANOTE_TOKEN, "$calendar|$it") }
                return
            }
        }
    }

    private suspend fun omanote(account: String, touched: MutableSet<String>) {
        val now = state.get()
        val calendar = now.omanoteCalendar ?: return
        val token = tokenFor(calendar, now) ?: return watching(calendar) { watchOmanote() }
        watching(calendar) {
            suspend fun take(events: List<GoogleEvent>, zone: ZoneId) {
                // The second half of a split series first, while the first half's todo is still here to copy.
                for (event in events) splitOff(account, calendar, event, zone)?.let { touched += it }
                for (event in events) applyOwn(account, event, zone)?.let { touched += it }
            }
            try {
                changes(calendar, token, ::take)
            } catch (e: CalendarTrouble.TokenExpired) {
                changes(calendar, null) { events, zone ->
                    take(events, zone)
                    // A fresh list leaves out what was deleted, as on the main calendar.
                    val seen = events.mapTo(HashSet()) { it.id }
                    for (link in db.calendar().all().map { it.row }) {
                        if (link.account != account || link.fromGoogle || link.calendarId != calendar || link.deletedAt != null || link.eventId in seen || !stillAhead(link)) continue
                        val event = try { api.event(calendar, link.eventId) } catch (_: CalendarTrouble.NotFound) { GoogleEvent(link.eventId, status = "cancelled") }
                        applyOwn(account, event, zone)?.let { touched += it }
                    }
                }
            }
        }
    }

    /** The whole calendar deleted in Google takes no todo with it: another is made for what's written next. */
    private suspend fun watching(calendar: String, block: suspend () -> Unit) {
        try { block() } catch (_: CalendarTrouble.NotFound) { if (state.get().omanoteCalendar == calendar) state.set(CalendarStateStore.CALENDAR, null) }
    }

    private fun changedAt(event: GoogleEvent) = runCatching { OffsetDateTime.parse(event.updated).toInstant().toEpochMilli() }.getOrDefault(0)

    /** One of omanote's own events, changed in Google; the todo it touched, if any. */
    private suspend fun applyOwn(account: String, event: GoogleEvent, zone: ZoneId): String? {
        val known = db.calendar().byEvent(account, event.id)?.row ?: return null
        if (known.fromGoogle || event.updated != null && event.updated == known.googleUpdated) return null
        if (event.status != "cancelled") return db.transaction { changeOwn(known.id, event, zone) }
        if (known.deletedAt != null) return null
        // Moved to the main calendar, not deleted: it's followed there.
        if (known.calendarId != "primary") {
            val there = try { api.event("primary", event.id) } catch (_: CalendarTrouble.NotFound) { null }
            if (there != null && there.status != "cancelled") return db.transaction { changeOwn(known.id, there, zone, calendar = "primary") }
        }
        return db.transaction { goneOwn(known.id, event) }
    }

    private suspend fun goneOwn(linkId: String, event: GoogleEvent): String? {
        val link = db.calendar().get(linkId)?.row?.takeIf { it.deletedAt == null } ?: return null
        val now = clock.now()
        val at = changedAt(event)
        val gone = link.copy(googleUpdated = event.updated, deletedAt = now)
        if (link.itemKind == "event") {
            val entry = db.events().get(link.itemId)?.row
            if (entry != null && entry.deletedAt == null && !entry.ofATodo()) {
                // Changed here after that: it's sent, which brings the event back.
                if ((entry.updatedAt ?: entry.createdAt) > at && shapeOf(entry, null) != link.sent) return null
                repos.events.softDelete(entry.id)
            }
            repos.calendarLinks.upsert(gone)
            return null
        }
        val todo = db.todos().get(link.itemId)?.row?.takeIf { it.deletedAt == null }
        if (todo != null) {
            if (todo.updatedAt > at && shapeOf(todo) != link.sent) return null
            todos.softDelete(todo, now)
        }
        repos.calendarLinks.upsert(gone)
        return todo?.id
    }

    /** What a ticked todo logged is omanote's own record, and read-only here too. */
    private fun EventEntry.ofATodo() = sourceType == "todo_completed"

    private suspend fun changeOwn(linkId: String, event: GoogleEvent, zone: ZoneId, calendar: String? = null): String? {
        val link = db.calendar().get(linkId)?.row ?: return null
        val at = changedAt(event)
        // Deleted, then undeleted in Google.
        val back = link.deletedAt != null
        if (back && at <= link.deletedAt!!) return null
        val base = link.sent
        // Google's name for it, unless it only spells the same one differently.
        val title = event.summary?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null }?.takeIf { it != base.title && event.summary.trim() != base.title } ?: base.title
        val usual = if (event.start?.dateTime == null) DAY_MINUTES else BLOCK_MINUTES
        val next = link.copy(
            calendarId = calendar ?: link.calendarId, googleUpdated = event.updated, deletedAt = null, minutes = minutesOf(event).takeIf { it != usual } ?: 0,
            // Someone whose name went with a rename in Google is still on the event there: omanote doesn't uninvite them.
            guests = link.guests?.filter { it in guestsIn(title) }?.ifEmpty { null },
        )
        if (link.itemKind == "event") {
            val entry = db.events().get(link.itemId)?.row ?: return null
            if (entry.ofATodo()) { if (!back) repos.calendarLinks.upsert(next); return null }
            if (entry.deletedAt != null) { if (back) repos.events.restore(entry.id) else return null }
            val said = event.description?.trim()?.ifEmpty { null }
            val notes = if (said == base.notes) base.notes else said?.let { plainText(it, Int.MAX_VALUE) }?.ifEmpty { null }
            val moment = (momentOf(event.start, zone) as? Instant)?.toEpochMilli()?.takeIf { it / 1000 != (base.at ?: 0) / 1000 } ?: base.at
            val mine = (entry.updatedAt ?: entry.createdAt) > at
            val local = shapeOf(entry, null)
            repos.calendarLinks.upsert(next.copy(sent = base.copy(title = title, notes = notes, at = moment)))
            val changed = entry.copy(
                label = if (title != base.title && !(mine && local.title != base.title)) title else entry.label,
                notes = if (notes != base.notes && !(mine && local.notes != base.notes)) notes else entry.notes,
                loggedAt = if (moment != null && moment != base.at && !(mine && local.at != base.at)) moment else entry.loggedAt,
            )
            if (changed != entry) repos.events.upsert(changed.copy(deletedAt = null))
            return null
        }
        var todo = db.todos().get(link.itemId)?.row ?: return null
        if (todo.deletedAt != null) { if (back) todo = todo.copy(deletedAt = null) else return null }
        val time = ownTime(event, base, zone)
        val incoming = (time ?: base).copy(title = title)
        val mine = todo.updatedAt > at
        val local = shapeOf(todo)
        var changed = todo
        if (title != base.title && !(mine && local.title != base.title)) changed = changed.copy(title = title)
        if (time != null && !(mine && (local.date != base.date || local.time != base.time || local.rule != base.rule))) {
            val due = dueOf(incoming, todo.takeIf { incoming.rule == base.rule || incoming.rule?.untilDateKey != null }) ?: todo.dueDateKey
            if (nothingLeft(incoming.rule, due)) {
                todos.softDelete(todo, clock.now())
                repos.calendarLinks.upsert(next.copy(sent = incoming, deletedAt = clock.now()))
                return todo.id
            }
            changed = changed.copy(dueDateKey = due, dueTime = incoming.time, recurrence = incoming.rule, reminderFiredAt = null)
        }
        repos.calendarLinks.upsert(next.copy(sent = incoming))
        if (changed == todo && !back) return null
        repos.todos.upsert(changed)
        return changed.id
    }

    /**
     * [base] at the time [event] is at now, or null when that hasn't changed or is a pattern omanote can't repeat.
     * It was sent as a time of day wherever this device was then: it hasn't moved if it's still that in
     * the event's own zone, or here. One that has moved is at the time Google shows for it here.
     */
    private fun ownTime(event: GoogleEvent, base: SentShape, zone: ZoneId): SentShape? {
        val start = event.start ?: return null
        val madeIn = start.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
        fun at(z: ZoneId): Pair<String, String?>? = if (start.dateTime == null) start.date?.let { it to null }
        else (momentOf(start, madeIn) as? Instant)?.atZone(z)?.let { it.toLocalDate().toString() to "%02d:%02d".format(it.hour, it.minute) }
        val there = at(madeIn) ?: return null
        val here = at(clock.zone) ?: return null
        val lines = event.recurrence.orEmpty()
        val was = base.rule
        val first = firstDay(base)
        val rule = if (lines.isEmpty()) null else ruleFromGoogle(lines, there.first, madeIn)?.tidy()
        val sameRule = if (was == null) lines.isEmpty() else lines.toSet() == ruleToGoogle(was, base.time, madeIn).toSet() || rule?.copy(anchorDateKey = was.anchorDateKey) == was
        if (sameRule && (there == first to base.time || here == first to base.time)) return null
        if (lines.isEmpty()) return base.copy(date = here.first, time = here.second, rule = null)
        // Another day there than here: "every Monday" there isn't Monday.
        if (there.first != here.first) return null
        val next = when {
            sameRule && was != null -> if (here.first == first) was else was.copy(anchorDateKey = here.first)
            else -> rule ?: return null
        }
        return base.copy(date = next.anchorDateKey, time = here.second, rule = next)
    }

    /**
     * "This and following" changed in Google: it ends omanote's series and carries on in an event of its
     * own, named after the first ("<id>_R20261225T080000"). That one gets a todo like the first's.
     */
    private suspend fun splitOff(account: String, calendar: String, event: GoogleEvent, zone: ZoneId): String? {
        val first = event.id.substringBefore("_R", "").ifEmpty { return null }
        if (event.status == "cancelled" || event.recurringEventId != null) return null
        return db.transaction {
            if (db.calendar().byEvent(account, event.id) != null) return@transaction null
            val link = db.calendar().byEvent(account, first)?.row?.takeIf { it.deletedAt == null && !it.fromGoogle && it.itemKind == "todo" } ?: return@transaction null
            val todo = db.todos().get(link.itemId)?.row?.takeIf { it.deletedAt == null && it.recurrence != null } ?: return@transaction null
            val id = importedTodoId(account, event.id)
            if (db.todos().get(id) != null || db.sync().tombstone("todos", id) != null) return@transaction null
            val title = event.summary?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null } ?: link.sent.title
            val shape = (ownTime(event, link.sent, zone) ?: return@transaction null).copy(title = title)
            val due = dueOf(shape, null) ?: return@transaction null
            repos.todos.upsert(todo.copy(id = id, title = title, dueDateKey = due, dueTime = shape.time, recurrence = shape.rule, status = "open", completedAt = null, reminderFiredAt = null, createdAt = clock.now(), createdDateKey = due))
            repos.calendarLinks.upsert(CalendarLink(linkId(id, account), "todo", id, account, calendar, event.id, fromGoogle = false, sent = shape, googleUpdated = event.updated))
            id
        }
    }

    /** The day it's due: its own, or a series' next from today. [current] keeps a series where it had got to. */
    private fun dueOf(shape: SentShape, current: Todo?): String? {
        val rule = shape.rule ?: return shape.date
        current?.dueDateKey?.let { if (occursOnDateKey(rule, it)) return it }
        return nextOccurrenceOnOrAfter(rule, today())
    }

    private companion object { const val MAX_PAGES = 40 }
}
