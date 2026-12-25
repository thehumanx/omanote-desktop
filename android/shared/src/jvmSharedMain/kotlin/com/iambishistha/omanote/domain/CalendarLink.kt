package com.iambishistha.omanote.domain

import kotlinx.serialization.Serializable

/** What a Google event carries of an item, as last sent or received. Kept by field, so an edit sends only what changed. */
@Serializable
data class SentShape(
    val title: String,
    /** A todo's day; a repeating one's first day, as the day it's due moves on by itself. */
    val date: String,
    val time: String? = null,
    val rule: RecurrenceRule? = null,
    val notes: String? = null,
    /** A logged event's moment; null for a todo. */
    val at: Long? = null,
)

/**
 * An item and its event in Google Calendar (spec 2026-12-24-calendar-sync-design). Synced between
 * paired devices, so either can carry on where the other left off. Deleted once the event is gone.
 */
@Serializable
data class CalendarLink(
    /** [linkId]. */
    val id: String,
    /** "todo" or "event". */
    val itemKind: String,
    val itemId: String,
    /** Which Google account, as [accountKey]: never the address itself. */
    val account: String,
    val calendarId: String,
    val eventId: String,
    /** The event came from Google; otherwise omanote made it. */
    val fromGoogle: Boolean,
    /** Yours to change: not a meeting someone else set up. */
    val owned: Boolean = true,
    /** A pattern omanote can't repeat, or anything else whose time must never be sent back. */
    val timeFixed: Boolean = false,
    val sent: SentShape,
    /** Google's own "last changed", to tell its changes from the echo of ours. */
    val googleUpdated: String? = null,
    /** When it starts ("2026-12-24T10:00", or a day) in [zone], and how long it lasts. From Google only. */
    val start: String? = null,
    val minutes: Int = 0,
    val zone: String? = null,
    /** The [start] its todo ticked itself for, and when that was: it doesn't do it twice. */
    val tickedFor: String? = null,
    val tickedAt: Long? = null,
    /** Guests omanote invited, from "@name@example.com" in the title. */
    val guests: List<String>? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val deletedAt: Long? = null,
)

fun linkId(itemId: String, account: String): String = "$itemId|$account"

/** True for a todo that ticked itself when its meeting ended: nobody did it, so it isn't counted or logged. */
fun Todo.tickedItself(link: CalendarLink?): Boolean = status == "done" && completedAt != null && completedAt == link?.tickedAt
