package com.iambishistha.omanote.data.calendar

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.IOException
import java.net.URLEncoder

/** One web request, so tests can stand in for Google. Throws [IOException] when it can't be reached. */
fun interface CalendarHttp {
    suspend fun send(method: String, url: String, body: String?, token: String): Reply

    class Reply(val status: Int, val body: String, val retryAfterSeconds: Long? = null)
}

/** This device's sign-in to Google. */
interface CalendarAuth {
    /** A working access token; a new one when [renew]. Throws [CalendarTrouble.SignInNeeded] when only the person can fix it. */
    suspend fun token(renew: Boolean = false): String

    /** Forgets the sign-in on this device. */
    suspend fun forget()
}

/** What can go wrong. The messages name no event, address or token. */
sealed class CalendarTrouble(message: String) : Exception(message) {
    class SignInNeeded : CalendarTrouble("Google needs you to sign in again")
    class Offline : CalendarTrouble("Google Calendar can't be reached")
    /** [waitMs]: how long Google said, if it did. */
    class SlowDown(val waitMs: Long?) : CalendarTrouble("Google asked to wait")
    /** The sync token has expired: read everything again. */
    class TokenExpired : CalendarTrouble("Google asked for a fresh start")
    class NotFound : CalendarTrouble("No longer in Google Calendar")
    class Exists : CalendarTrouble("Already in Google Calendar")
    /** Google won't take this one; asking again won't help. */
    class Refused(val status: Int) : CalendarTrouble("Google refused a change ($status)")
}

@Serializable data class GoogleTime(val date: String? = null, val dateTime: String? = null, val timeZone: String? = null)
@Serializable data class GooglePerson(val email: String? = null, val self: Boolean = false, val responseStatus: String? = null)
@Serializable data class GoogleEntryPoint(val entryPointType: String? = null, val uri: String? = null)
@Serializable data class GoogleConference(val entryPoints: List<GoogleEntryPoint> = emptyList())
@Serializable data class GooglePrivate(val private: Map<String, String> = emptyMap())

@Serializable
data class GoogleEvent(
    val id: String,
    val status: String? = null,
    val summary: String? = null,
    val description: String? = null,
    val location: String? = null,
    val hangoutLink: String? = null,
    val conferenceData: GoogleConference? = null,
    val start: GoogleTime? = null,
    val end: GoogleTime? = null,
    val recurrence: List<String>? = null,
    val recurringEventId: String? = null,
    val updated: String? = null,
    val eventType: String? = null,
    val organizer: GooglePerson? = null,
    val attendees: List<GooglePerson>? = null,
    val extendedProperties: GooglePrivate? = null,
)

@Serializable data class GoogleEvents(val items: List<GoogleEvent> = emptyList(), val nextPageToken: String? = null, val nextSyncToken: String? = null, val timeZone: String? = null)
@Serializable data class GoogleCalendar(val id: String, val summary: String? = null, val description: String? = null, val accessRole: String? = null)
@Serializable private data class GoogleCalendars(val items: List<GoogleCalendar> = emptyList(), val nextPageToken: String? = null)

/** The few calls to Google Calendar omanote makes. */
class GoogleCalendarApi(private val http: CalendarHttp, private val auth: CalendarAuth) {
    suspend fun primary(): GoogleCalendar = call("GET", "/calendars/primary", GoogleCalendar.serializer())

    /** One page of a calendar: what changed since [syncToken], or everything from [timeMin] on. */
    suspend fun events(calendarId: String, syncToken: String?, timeMin: String?, pageToken: String?): GoogleEvents = call(
        "GET",
        path(calendarId) + query("singleEvents" to "false", "maxResults" to "250", "syncToken" to syncToken, "timeMin" to timeMin.takeIf { syncToken == null }, "pageToken" to pageToken),
        GoogleEvents.serializer(),
    )

    suspend fun event(calendarId: String, id: String): GoogleEvent = call("GET", path(calendarId, id), GoogleEvent.serializer())

    /** Its guests exactly as Google has them: sending guests back replaces them all, so nothing about them may be lost. */
    suspend fun guests(calendarId: String, id: String): List<JsonObject> =
        call("GET", path(calendarId, id), JsonObject.serializer())["attendees"]?.jsonArray?.map { it.jsonObject }.orEmpty()

    /** The next few days a repeating event falls on. */
    suspend fun instances(calendarId: String, id: String, timeMin: String): List<GoogleEvent> =
        call("GET", path(calendarId, id) + "/instances" + query("timeMin" to timeMin, "maxResults" to "10"), GoogleEvents.serializer()).items

    suspend fun insert(calendarId: String, event: JsonObject): GoogleEvent =
        call("POST", path(calendarId) + query("sendUpdates" to "all".takeIf { "attendees" in event }), GoogleEvent.serializer(), event)

    /** Changes only the fields given. [tell] lets Google write to the event's guests. */
    suspend fun patch(calendarId: String, id: String, change: JsonObject, tell: Boolean = false): GoogleEvent =
        call("PATCH", path(calendarId, id) + query("sendUpdates" to if (tell) "all" else "none"), GoogleEvent.serializer(), change)

    suspend fun delete(calendarId: String, id: String, tell: Boolean = false) {
        request("DELETE", path(calendarId, id) + query("sendUpdates" to if (tell) "all" else "none"), null)
    }

    /** The calendar todos go to, found by the mark in its description, made when there's none. */
    suspend fun omanoteCalendar(): String {
        marked().minOrNull()?.let { return it }
        val made = call("POST", "/calendars", GoogleCalendar.serializer(), buildJsonObject {
            put("summary", JsonPrimitive("omanote")); put("description", JsonPrimitive("Your todos and events from omanote. $CALENDAR_MARK"))
        })
        try {
            request("PATCH", "/users/me/calendarList/${made.id.enc()}?colorRgbFormat=true", buildJsonObject {
                put("backgroundColor", JsonPrimitive("#3B5F0A")); put("foregroundColor", JsonPrimitive("#FFFFFF"))
            })
        } catch (_: CalendarTrouble.Refused) { /* Only its colour. */ } catch (_: CalendarTrouble.NotFound) { }
        // Another device may have made one in the same moment: every device settles on the same one, and this
        // one takes back only the calendar it just made, still empty.
        val keep = marked().minOrNull() ?: made.id
        if (keep != made.id) request("DELETE", "/calendars/${made.id.enc()}", null)
        return keep
    }

    private suspend fun marked(): List<String> {
        val found = mutableListOf<String>()
        var page: String? = null
        do {
            val list = call("GET", "/users/me/calendarList" + query("maxResults" to "250", "minAccessRole" to "owner", "pageToken" to page), GoogleCalendars.serializer())
            found += list.items.filter { it.description?.contains(CALENDAR_MARK) == true }.map { it.id }
            page = list.nextPageToken
        } while (page != null)
        return found
    }

    private suspend fun <T> call(method: String, path: String, type: KSerializer<T>, body: JsonObject? = null): T {
        val text = request(method, path, body)
        return try { JSON.decodeFromString(type, text) } catch (e: IllegalArgumentException) { throw CalendarTrouble.Offline() }
    }

    private suspend fun request(method: String, path: String, body: JsonObject?): String {
        suspend fun once(token: String) = try {
            http.send(method, BASE + path, body?.toString(), token)
        } catch (e: CancellationException) { throw e } catch (e: IOException) { throw CalendarTrouble.Offline() }
        var reply = once(auth.token())
        if (reply.status == 401) reply = once(auth.token(renew = true))
        val wait = reply.retryAfterSeconds?.coerceIn(1, 3600)?.times(1000)
        return when (reply.status) {
            in 200..299 -> reply.body
            401 -> throw CalendarTrouble.SignInNeeded()
            403 -> throw if (SLOW.any { it in reply.body }) CalendarTrouble.SlowDown(wait) else if ("insufficientPermissions" in reply.body) CalendarTrouble.SignInNeeded() else CalendarTrouble.Refused(403)
            404 -> throw CalendarTrouble.NotFound()
            409 -> throw CalendarTrouble.Exists()
            410 -> throw if ("syncToken=" in path) CalendarTrouble.TokenExpired() else CalendarTrouble.NotFound()
            429 -> throw CalendarTrouble.SlowDown(wait)
            in 500..599 -> throw CalendarTrouble.SlowDown(wait)
            else -> throw CalendarTrouble.Refused(reply.status)
        }
    }

    private fun path(calendarId: String, id: String? = null) = "/calendars/${calendarId.enc()}/events" + (id?.let { "/" + it.enc() } ?: "")
    private fun query(vararg pairs: Pair<String, String?>) = pairs.filter { it.second != null }.joinToString("&") { (k, v) -> "$k=${v!!.enc()}" }.let { if (it.isEmpty()) "" else "?$it" }

    companion object {
        const val BASE = "https://www.googleapis.com/calendar/v3"
        const val CALENDAR_MARK = "(omanote-apps)"
        private val SLOW = listOf("rateLimitExceeded", "userRateLimitExceeded", "quotaExceeded")
        private val JSON = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        private fun String.enc() = URLEncoder.encode(this, "UTF-8").replace("+", "%20")
    }
}
