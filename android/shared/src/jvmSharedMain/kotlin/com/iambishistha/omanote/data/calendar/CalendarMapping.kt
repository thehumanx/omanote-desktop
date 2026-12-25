package com.iambishistha.omanote.data.calendar

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.RecurrenceRule
import com.iambishistha.omanote.domain.RichSegment
import com.iambishistha.omanote.domain.SentShape
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.nextOccurrenceOnOrAfter
import com.iambishistha.omanote.domain.richTextSegments
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal const val DAY_MINUTES = 1440
/** How long a todo is in the calendar. */
internal const val BLOCK_MINUTES = 15
internal const val IMPORT_FOLDER = "Synced from GCal"
internal const val CANNOT_REPEAT = "This repeats in Google Calendar in a way omanote can't, so only its next date is here. The one after comes when it's done."

private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

/** An account's name in synced data: not the address. */
fun accountKey(address: String): String = hash("omanote-calendar|" + address.trim().lowercase()).take(24)

/** The same on every device that brings this event in, so Wi-Fi sync sees one todo. */
fun importedTodoId(account: String, eventId: String): String = IMPORTED + hash("$account|$eventId").take(32)
internal const val IMPORTED = "gcal-"

/** The same on every device that sends this item, so Google takes it once. Google allows a–v and 0–9. */
fun exportedEventId(itemKind: String, itemId: String): String = "om" + hash("$itemKind|$itemId").take(40)

/** The same pattern written the same way, so two spellings of it aren't a change. */
internal fun RecurrenceRule.tidy() = copy(
    byWeekday = byWeekday?.sortedWith(compareBy({ it.weekday }, { it.ordinal ?: 0 }))?.ifEmpty { null },
    exceptions = exceptions?.distinct()?.sorted()?.ifEmpty { null },
    count = count.takeIf { untilDateKey == null },
)

/** What Google would hold of this todo. Its notes stay out: they never go. */
fun shapeOf(todo: Todo): SentShape {
    val rule = todo.recurrence?.tidy()
    return SentShape(todo.title.trim(), rule?.anchorDateKey ?: todo.dueDateKey ?: todo.createdDateKey, todo.dueTime, rule)
}

/**
 * What Google would hold of this event; one a ticked todo made is named "✅ Pay rent", and has no name
 * once that todo is erased, so it's left as it is. Its moment is the same in every zone.
 */
fun shapeOf(event: EventEntry, todoTitle: String?): SentShape {
    val title = if (event.sourceType == "todo_completed") todoTitle?.trim()?.ifEmpty { null }?.let { "✅ $it" }.orEmpty() else event.label.trim()
    return SentShape(title, date = "", notes = event.notes?.trim()?.ifEmpty { null }, at = event.loggedAt)
}

internal fun str(v: String): JsonElement = JsonPrimitive(v)

/** A start or end. The other form is cleared by name, or a patch would leave both. */
private fun googleTime(at: LocalDateTime?, date: LocalDate, zone: ZoneId): JsonObject = buildJsonObject {
    if (at == null) { put("date", str(date.toString())); put("dateTime", JsonNull); put("timeZone", JsonNull) }
    else { put("dateTime", str("%sT%02d:%02d:%02d".format(at.toLocalDate(), at.hour, at.minute, at.second))); put("date", JsonNull); put("timeZone", str(zone.id)) }
}

/** The first day a repeating todo falls on: Google shows an event on its start date even when its pattern skips it. */
internal fun firstDay(shape: SentShape): String = shape.rule?.let { nextOccurrenceOnOrAfter(it.copy(exceptions = null), it.anchorDateKey) } ?: shape.date

/** When [shape] is and for how long, as Google's fields. */
internal fun timeFields(shape: SentShape, minutes: Int, zone: ZoneId): Map<String, JsonElement> {
    // Whole days are an all-day event's length, not that of something at a time.
    val timed = (minutes.takeIf { it % DAY_MINUTES != 0 } ?: BLOCK_MINUTES).toLong()
    if (shape.at != null) {
        val at = Instant.ofEpochMilli(shape.at).atZone(zone).toLocalDateTime()
        return mapOf("start" to googleTime(at, at.toLocalDate(), zone), "end" to googleTime(at.plusMinutes(timed), at.toLocalDate(), zone))
    }
    val day = LocalDate.parse(firstDay(shape))
    val time = shape.time
    val span = if (time == null) {
        val days = ((minutes + DAY_MINUTES - 1) / DAY_MINUTES).coerceAtLeast(1)
        mapOf("start" to googleTime(null, day, zone), "end" to googleTime(null, day.plusDays(days.toLong()), zone))
    } else {
        val at = day.atTime(LocalTime.parse(time))
        val end = at.plusMinutes(timed)
        mapOf("start" to googleTime(at, day, zone), "end" to googleTime(end, end.toLocalDate(), zone))
    }
    return span + ("recurrence" to (shape.rule?.let { JsonArray(ruleToGoogle(it, time, zone).map(::str)) } ?: JsonArray(emptyList())))
}

/** A Google event as omanote reads it. */
internal class ReadEvent(val event: GoogleEvent, val shape: SentShape, val start: String, val minutes: Int, val zone: ZoneId, val timeFixed: Boolean, val owned: Boolean) {
    val updated: Long = runCatching { OffsetDateTime.parse(event.updated).toInstant().toEpochMilli() }.getOrDefault(0)
}

/** The day and time as the calendar shows them, whatever zone this device is in: every device reads the same. */
internal fun readTime(time: GoogleTime?): Pair<String, String?>? = when {
    time?.dateTime != null && time.dateTime.length >= 16 -> time.dateTime.take(10) to time.dateTime.substring(11, 16)
    time?.date != null -> time.date to null
    else -> null
}

/** A start or end as something to compare: the moment, whatever zone it's written in, or the day. */
internal fun momentOf(time: GoogleTime?, device: ZoneId): Any? {
    val at = time?.dateTime ?: return time?.date
    return runCatching { OffsetDateTime.parse(at).toInstant() }.getOrElse {
        val zone = time.timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: device
        runCatching { LocalDateTime.parse(at).atZone(zone).toInstant() }.getOrNull()
    }
}

internal fun minutesOf(event: GoogleEvent): Int = runCatching {
    val s = event.start!!; val e = event.end!!
    if (s.dateTime != null) Duration.between(OffsetDateTime.parse(s.dateTime), OffsetDateTime.parse(e.dateTime)).toMinutes().toInt()
    else ChronoUnit.DAYS.between(LocalDate.parse(s.date), LocalDate.parse(e.date)).toInt() * DAY_MINUTES
}.getOrDefault(0).coerceAtLeast(0)

/** Not a plan of yours: a birthday, where you're working, or a meeting you said no to. */
internal fun GoogleEvent.ignored() = eventType == "birthday" || eventType == "workingLocation" || attendees.orEmpty().any { it.self && it.responseStatus == "declined" }

internal fun GoogleEvent.madeByOmanote() = extendedProperties?.private?.get("omanoteOrigin") == "omanote"

internal fun GoogleEvent.hasOtherGuests() = attendees.orEmpty().any { !it.self }

/** Who a todo invites: every "@name@example.com" in its name. */
internal fun guestsIn(title: String): List<String> = richTextSegments(title).filterIsInstance<RichSegment.Mention>().map { it.email }.distinct()

/** Its description as text, then the video call and the place. */
internal fun notesOf(event: GoogleEvent, timeFixed: Boolean): String? {
    val call = event.hangoutLink ?: event.conferenceData?.entryPoints?.firstOrNull { it.entryPointType == "video" }?.uri
    return listOfNotNull(
        CANNOT_REPEAT.takeIf { timeFixed }, event.description?.let(::plainText), call?.let { "Video call: $it" }, event.location?.trim()?.ifEmpty { null }?.let { "Place: $it" },
    ).filter { it.isNotBlank() }.joinToString("\n\n").ifEmpty { null }
}

private val BREAK = Regex("(?i)<br\\s*/?>|</(p|div|li|ul|ol|h[1-6])>")
private val TAG = Regex("</?[a-zA-Z][^>]*>")
private val ENTITY = Regex("&(#\\d{1,7}|amp|lt|gt|quot|nbsp|apos);")

/** Google keeps descriptions as HTML. Only its words are kept, and never read as anything else. */
internal fun plainText(html: String, limit: Int = 8_000): String = html.replace(BREAK, "\n").replace(TAG, "").replace(ENTITY) { m ->
    when (val e = m.groupValues[1]) {
        "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "nbsp" -> " "; "apos" -> "'"
        else -> e.drop(1).toInt().takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) } ?: ""
    }
}.replace(Regex("\n{3,}"), "\n\n").trim().take(limit)

/** When the meeting a todo stands for ends, going by the todo's own day and time (moving on, or snoozed, it ends later). */
internal fun endOf(todo: Todo, link: CalendarLink, device: ZoneId): Long? {
    return endOf(todo.dueDateKey, todo.dueTime, link, device)
}

/** When the meeting itself ends, wherever its todo has been moved to. */
internal fun endOf(link: CalendarLink, device: ZoneId): Long? = link.start?.let { endOf(it.substringBefore('T'), it.substringAfter('T', "").ifEmpty { null }, link, device) }

private fun endOf(date: String?, at: String?, link: CalendarLink, device: ZoneId): Long? {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
    val zone = link.zoneOr(device)
    val time = at?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    val end = if (time == null) day.plusDays(((link.minutes + DAY_MINUTES - 1) / DAY_MINUTES).coerceAtLeast(1).toLong()).atStartOfDay()
    else day.atTime(time).plusMinutes(link.minutes.toLong())
    return end.atZone(zone).toInstant().toEpochMilli()
}

private fun CalendarLink.zoneOr(device: ZoneId): ZoneId = zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: device

/**
 * The zone a todo's date and time are in. A meeting from Google keeps its calendar's, so away from home
 * its reminder comes when it starts; everything else is due at that time wherever you are.
 */
suspend fun OmanoteDb.zoneOf(todoId: String, device: ZoneId): ZoneId =
    calendar().byItem(todoId).firstOrNull { it.row.fromGoogle && it.row.deletedAt == null }?.row?.zoneOr(device) ?: device

internal fun startOf(todo: Todo): String = todo.dueDateKey.orEmpty() + (todo.dueTime?.let { "T$it" } ?: "")

/** A meeting's notes ([notesOf]) in parts, for showing: its video call, its place, and the rest. */
data class MeetingDetails(val call: String?, val place: String?, val text: String?)

fun meetingDetails(notes: String?): MeetingDetails? {
    val parts = notes?.trim()?.ifEmpty { null }?.split("\n\n")?.toMutableList() ?: return null
    fun last(prefix: String): String? = parts.lastOrNull()?.takeIf { it.startsWith(prefix) }?.also { parts.removeAt(parts.lastIndex) }?.removePrefix(prefix)?.trim()?.ifEmpty { null }
    val place = last("Place: ")
    val call = last("Video call: https://")?.let { "https://$it" }
    return MeetingDetails(call, place, parts.joinToString("\n\n").trim().ifEmpty { null })
}
