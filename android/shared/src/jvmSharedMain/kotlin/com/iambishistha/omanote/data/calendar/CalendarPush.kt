package com.iambishistha.omanote.data.calendar

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.SentShape
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.linkId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import java.time.ZoneId

/**
 * omanote → Google. What to send is found by comparing every item with what its link says was last
 * sent, so nothing is queued and a crash loses nothing.
 */
internal class CalendarPush(
    private val db: OmanoteDb,
    private val repos: Repositories,
    private val api: GoogleCalendarApi,
    private val state: CalendarStateStore,
    private val clock: Clock,
) {
    /** What Google refused, by item: not asked again until the item changes. */
    private val refused = mutableMapOf<String, SentShape>()
    /** Deletions Google refused, by item: not asked again while omanote stays open. */
    private val refusedDeletions = mutableSetOf<String>()

    private class Item(val kind: String, val id: String, val shape: SentShape, val updatedAt: Long, val deletedAt: Long?, val exportable: Boolean)

    /** Sends everything that's waiting. The wait in ms until a fresh deletion may go, or null. */
    suspend fun run(account: String): Long? {
        val connectedAt = state.get().connectedAt
        val items = items()
        val links = db.calendar().all().map { it.row }
        val mine = links.filter { it.account == account }.associateBy { it.itemId }
        val fromGoogle = links.filter { it.fromGoogle }.mapTo(HashSet()) { it.itemId }
        val baseline = db.calendar().baseline().associate { it.itemId to it.shape }
        var later: Long? = null

        for (link in mine.values) {
            if (link.deletedAt != null) continue
            val item = items[link.itemId]
            if (item == null || item.deletedAt != null) { if (link.itemId in refusedDeletions) continue } else refusedDeletions -= link.itemId
            if (item == null) {
                // Emptied from Trash. Without a mark saying so, it's an item Wi-Fi sync hasn't brought yet.
                if (db.sync().tombstone(if (link.itemKind == "event") "events" else "todos", link.itemId) != null) attemptDeletion(link.itemId) { remove(link, clock.now()) }
            } else if (item.deletedAt != null) {
                val wait = item.deletedAt + UNDO_MS - clock.now()
                if (wait > 0) later = minOf(later ?: wait, wait) else attemptDeletion(link.itemId) { remove(link, item.updatedAt) }
            }
        }
        for (item in items.values) {
            if (item.deletedAt != null || item.shape.title.isEmpty() || refused[item.id] == item.shape) continue
            val link = mine[item.id]
            when {
                link == null -> {
                    val old = item.updatedAt < connectedAt || baseline[item.id] == item.shape
                    if (item.exportable && !old && item.id !in fromGoogle && !item.id.startsWith(IMPORTED)) attempt(item.id, item.shape) { add(item, account) }
                }
                link.deletedAt != null -> if (item.exportable && item.updatedAt > link.deletedAt) attempt(item.id, item.shape) { bringBack(item, link) }
                differs(link, item.shape) -> attempt(item.id, item.shape) { change(item, link) }
            }
        }
        return later
    }

    /** What everything looks like now, for [CalendarBaselineEntity]. */
    suspend fun shapes(): List<CalendarBaselineEntity> = items().values.map { CalendarBaselineEntity(it.id, it.shape) }

    private suspend fun items(): Map<String, Item> {
        val todos = db.todos().all().map { it.row }
        val titles = todos.associate { it.id to it.title }
        val events = db.events().all().map { it.row }
        return todos.map { t: Todo -> Item("todo", t.id, shapeOf(t), t.updatedAt, t.deletedAt, exportable = t.status == "open") }.associateBy { it.id } +
            events.map { e: EventEntry -> Item("event", e.id, shapeOf(e, e.sourceTodoId?.let(titles::get)), e.updatedAt ?: e.createdAt, e.deletedAt, exportable = true) }.associateBy { it.id }
    }

    private fun differs(link: CalendarLink, now: SentShape): Boolean {
        val was = link.sent
        if (!link.fromGoogle) return now != was
        if (!link.owned) return false
        return now.title != was.title || !link.timeFixed && timeDiffers(was, now)
    }

    private fun timeDiffers(a: SentShape, b: SentShape) = a.date != b.date || a.time != b.time || a.rule != b.rule || a.at != b.at

    /** One item's trouble doesn't stop the others; the network's or the account's does. */
    private suspend fun attempt(id: String, shape: SentShape, block: suspend () -> Unit) {
        try { block(); refused.remove(id) } catch (e: CalendarTrouble.Refused) { refused[id] = shape }
    }

    private suspend fun attemptDeletion(id: String, block: suspend () -> Unit) {
        try { block() } catch (e: CalendarTrouble.Refused) { refusedDeletions += id }
    }

    private suspend fun calendar(): String = state.get().omanoteCalendar ?: api.omanoteCalendar().also { state.set(CalendarStateStore.CALENDAR, it) }

    /** [minutes]: how long it was made in Google, or 0. */
    private fun body(item: Item, minutes: Int = 0): JsonObject = buildJsonObject {
        put("status", str("confirmed"))
        put("summary", str(item.shape.title))
        if (item.kind == "event") put("description", item.shape.notes?.let(::str) ?: JsonNull)
        for ((k, v) in timeFields(item.shape, minutes.takeIf { it > 0 } ?: BLOCK_MINUTES, clock.zone)) put(k, v)
        put("extendedProperties", buildJsonObject { put("private", buildJsonObject { put("omanoteOrigin", str("omanote")) }) })
    }

    private suspend fun add(item: Item, account: String) {
        val id = exportedEventId(item.kind, item.id)
        var calendar = calendar()
        val sent = try {
            put(calendar, id, item)
        } catch (e: CalendarTrouble.NotFound) {
            // The omanote calendar was deleted in Google: make another.
            state.set(CalendarStateStore.CALENDAR, null)
            calendar = calendar()
            put(calendar, id, item)
        }
        save(CalendarLink(linkId(item.id, account), item.kind, item.id, account, calendar, id, fromGoogle = false, sent = item.shape, googleUpdated = sent.updated, guests = guests(item)))
    }

    /** A ticked todo's "✅" event invites nobody. */
    private fun guests(item: Item): List<String>? = if (item.kind == "todo") guestsIn(item.shape.title).ifEmpty { null } else null

    /**
     * The guest list after a new name, or null when it asks for no change: only people named in the todo come and
     * go, everyone else stays with their answers.
     */
    private suspend fun guestChange(item: Item, link: CalendarLink): JsonArray? {
        if (item.kind != "todo") return null
        val named = guestsIn(item.shape.title)
        val added = named - guestsIn(link.sent.title).toSet()
        val removed = link.guests.orEmpty() - named.toSet()
        if (added.isEmpty() && removed.isEmpty()) return null
        val there = api.guests(link.calendarId, link.eventId)
        fun JsonObject.email() = (get("email") as? JsonPrimitive)?.content?.lowercase()
        val stay = there.filter { it.email() !in removed }
        val next = stay + (added - stay.mapNotNull { it.email() }.toSet()).map(::guest)
        // Another device has done it already: Google would write to them all again.
        return if (next == there) null else JsonArray(next)
    }

    /** Whether Google already has [event] at the time [body] says. */
    private fun sameTime(event: GoogleEvent, body: JsonObject) = momentOf(event.start, clock.zone) == momentOf(body["start"]) && momentOf(event.end, clock.zone) == momentOf(body["end"])
    private fun momentOf(time: Any?): Any? = (time as JsonObject).let { t -> momentOf(GoogleTime((t["date"] as? JsonPrimitive)?.contentOrNull, (t["dateTime"] as? JsonPrimitive)?.contentOrNull, (t["timeZone"] as? JsonPrimitive)?.contentOrNull), clock.zone) }

    private fun guest(email: String) = JsonObject(mapOf("email" to str(email)))

    /** Who [link] has invited once the todo is named as in [item]. */
    private fun invited(item: Item, link: CalendarLink): List<String>? {
        if (item.kind != "todo") return link.guests
        val named = guestsIn(item.shape.title)
        return named.filter { it in link.guests.orEmpty() || it !in guestsIn(link.sent.title) }.ifEmpty { null }
    }

    private suspend fun put(calendar: String, id: String, item: Item): GoogleEvent {
        val guests = guests(item)
        val body = JsonObject(body(item) + (guests?.let { mapOf("attendees" to JsonArray(it.map(::guest))) } ?: emptyMap()))
        return try {
            api.insert(calendar, JsonObject(body.filterValues { it !is JsonNull } + ("id" to str(id)) + ("start" to clean(body["start"])) + ("end" to clean(body["end"]))))
        } catch (e: CalendarTrouble.Exists) {
            val there = api.event(calendar, id)
            if (guests == null || there.status == "cancelled") return api.patch(calendar, id, body, tell = guests != null)
            // Another device sent it first, or this one did and was cut off: its guests were written to then,
            // and may have answered. Only what differs goes, and only that is told.
            val invited = api.guests(calendar, id)
            val new = guests - invited.mapNotNull { (it["email"] as? JsonPrimitive)?.content?.lowercase() }.toSet()
            val same = sameTime(there, body)
            if (new.isEmpty() && same && there.summary == item.shape.title && there.recurrence.orEmpty() == (body["recurrence"] as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }) return there
            api.patch(calendar, id, JsonObject(body + ("attendees" to JsonArray(invited + new.map(::guest)))), tell = new.isNotEmpty() || !same)
        }
    }

    /** A new event has no other form to clear. */
    private fun clean(time: Any?) = JsonObject((time as JsonObject).filterValues { it !is JsonNull })

    private suspend fun change(item: Item, link: CalendarLink) {
        if (!link.fromGoogle) {
            val sent = try {
                val guests = guestChange(item, link)
                val body = body(item, link.minutes)
                // Asked first: another device may have moved it, and told them, already.
                val tell = guests != null || link.guests != null && timeDiffers(link.sent, item.shape) && !(link.sent.rule == item.shape.rule && sameTime(api.event(link.calendarId, link.eventId), body))
                api.patch(link.calendarId, link.eventId, JsonObject(body + (guests?.let { mapOf("attendees" to it) } ?: emptyMap())), tell)
            } catch (e: CalendarTrouble.NotFound) { add(item, link.account); return }
            save(link.copy(sent = item.shape, googleUpdated = sent.updated, guests = invited(item, link)))
            return
        }
        val event = try { api.event(link.calendarId, link.eventId) } catch (e: CalendarTrouble.NotFound) { return }
        // Changed in Google since it was last read: that's brought in first, and this goes next time.
        if (event.status == "cancelled" || event.updated != link.googleUpdated) return
        val moved = !link.timeFixed && timeDiffers(link.sent, item.shape)
        val zone = link.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: clock.zone
        val guests = guestChange(item, link)
        val change = buildJsonObject {
            guests?.let { put("attendees", it) }
            if (item.shape.title != link.sent.title) put("summary", str(item.shape.title))
            if (moved) for ((k, v) in timeFields(item.shape, link.minutes, zone)) if (k != "recurrence" || item.shape.rule != link.sent.rule || item.shape.rule != null && item.shape.time != link.sent.time) put(k, v)
        }
        val sent = api.patch(link.calendarId, link.eventId, change, tell = guests != null || moved && event.hasOtherGuests())
        val now = item.shape
        save(
            link.copy(
                sent = if (moved) now.copy(notes = link.sent.notes) else link.sent.copy(title = now.title), googleUpdated = sent.updated,
                start = if (moved) readTime(sent.start)?.let { (d, t) -> d + (t?.let { "T$it" } ?: "") } else link.start, minutes = if (moved) minutesOf(sent) else link.minutes,
                guests = invited(item, link),
            ),
        )
    }

    /** [asOf]: the deletion this answers, so a restore while Google was being asked still counts as later. */
    private suspend fun remove(link: CalendarLink, asOf: Long) {
        try {
            val tell = (link.fromGoogle && link.owned || link.guests != null) && api.event(link.calendarId, link.eventId).hasOtherGuests()
            api.delete(link.calendarId, link.eventId, tell)
        } catch (_: CalendarTrouble.NotFound) { /* Already gone. */ }
        save(link.copy(deletedAt = asOf))
    }

    /** Restored from Trash after its event had gone. */
    private suspend fun bringBack(item: Item, link: CalendarLink) {
        if (link.fromGoogle && link.owned) try {
            val sent = api.patch(link.calendarId, link.eventId, buildJsonObject { put("status", str("confirmed")) })
            save(link.copy(googleUpdated = sent.updated, deletedAt = null))
            return
        } catch (_: CalendarTrouble.NotFound) { } catch (_: CalendarTrouble.Refused) { }
        add(item, link.account)
    }

    private suspend fun save(link: CalendarLink) { db.transaction { repos.calendarLinks.upsert(link) } }

    companion object {
        /** Longer than the Undo toast stays. */
        const val UNDO_MS = 20_000L
    }
}
