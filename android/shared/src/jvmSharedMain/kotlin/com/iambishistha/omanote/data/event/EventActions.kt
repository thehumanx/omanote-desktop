package com.iambishistha.omanote.data.event

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.randomId
import com.iambishistha.omanote.domain.toDateKey

/** `createdDateKey` null: the day the event was logged on (localDateKey(loggedAt)). */
data class NewEvent(val label: String, val createdDateKey: String?, val loggedAt: Long? = null, val notes: String? = null)

data class EventEdit(val label: String, val loggedAt: Long, val notes: String? = null)

/**
 * convex/events.ts's rules. An event stays on the canvas day it was logged on; the events a
 * completed todo made belong to the todo and can't be edited, deleted or restored here.
 */
class EventActions(private val db: OmanoteDb, private val repos: Repositories, private val clock: Clock) {
    suspend fun event(id: String): EventEntry? = db.events().get(id)?.row

    suspend fun create(input: NewEvent): EventEntry = db.transaction {
        val loggedAt = input.loggedAt ?: clock.now()
        val event = repos.events.upsert(
            EventEntry(id = randomId(), label = input.label, notes = input.notes, loggedAt = loggedAt, createdDateKey = input.createdDateKey ?: toDateKey(loggedAt, clock.zone)),
        )
        record(event.id, "created", input.label, null, restorable = false)
        event
    }

    suspend fun update(id: String, edit: EventEdit) {
        db.transaction {
            val event = event(id)?.takeIf { it.deletedAt == null } ?: throw ActionError("Not found")
            if (event.sourceType == "todo_completed") throw ActionError("Todo-completed event entries are read-only")
            repos.events.upsert(event.copy(label = edit.label, loggedAt = edit.loggedAt, notes = edit.notes))
            record(id, "edited", edit.label, "Updated event entry", restorable = false)
        }
    }

    suspend fun delete(id: String) {
        db.transaction {
            val event = event(id)?.takeIf { it.deletedAt == null } ?: return@transaction
            if (event.sourceType == "todo_completed") throw ActionError("Todo-completed event entries are managed from todos")
            repos.events.softDelete(id)
            record(id, "deleted", event.label, null, restorable = true)
        }
    }

    suspend fun restore(id: String) {
        db.transaction {
            val event = event(id)?.takeIf { it.deletedAt != null } ?: return@transaction
            if (event.sourceType == "todo_completed") throw ActionError("Todo-completed event entries are managed from todos")
            repos.events.restore(id)
            record(id, "edited", event.label, "Restored event entry", restorable = false)
        }
    }

    private suspend fun record(itemId: String, action: String, title: String, diff: String?, restorable: Boolean) =
        repos.history.add(HistoryItem(id = randomId(), module = "event", action = action, itemId = itemId, itemTitle = title, diff = diff, restorable = restorable, timestamp = clock.now()))
}
