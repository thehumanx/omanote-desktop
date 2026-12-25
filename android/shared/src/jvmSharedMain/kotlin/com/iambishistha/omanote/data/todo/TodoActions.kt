package com.iambishistha.omanote.data.todo

import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.calendar.zoneOf
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.HistoryItem
import com.iambishistha.omanote.domain.RecurrenceRule
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.domain.conjugateTitleToPastTense
import com.iambishistha.omanote.domain.getLiveOccurrenceDateKey
import com.iambishistha.omanote.domain.isValidRecurrenceRule
import com.iambishistha.omanote.domain.nextOccurrenceOnOrAfter
import com.iambishistha.omanote.domain.occursOnDateKey
import com.iambishistha.omanote.domain.parseVirtualOccurrenceId
import com.iambishistha.omanote.domain.previousOccurrenceOnOrBefore
import com.iambishistha.omanote.domain.randomId
import com.iambishistha.omanote.domain.tickedItself
import com.iambishistha.omanote.domain.toDateKey
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.Instant

/** A rule the server would have refused, with the server's own message. Nothing was written. */
class ActionError(message: String) : Exception(message)

/** An optional edit to one field: leave it, clear it, or set it (`updateTodo`'s undefined / null / value). */
sealed interface Change<out T> {
    data object Keep : Change<Nothing>
    data object Clear : Change<Nothing>
    data class Set<T>(val value: T) : Change<T>
}

data class NewTodo(
    val title: String,
    val createdDateKey: String,
    val dueDateKey: String? = null,
    val dueTime: String? = null,
    val folderId: String? = null,
    val folderName: String? = null,
    val recurrence: RecurrenceRule? = null,
    val reminderEveryMinutes: Int? = null,
    val reminderUntil: Long? = null,
    val priority: String = "normal",
    /** A page's checklist block ties to its todo by this key (page-artifact-sync). */
    val clientKey: String? = null,
    /** The page that owns this todo; deleting the page deletes it too. */
    val pageId: String? = null,
    /** Set for one made elsewhere (the browser's extension): its own id and time. */
    val id: String? = null,
    val createdAt: Long? = null,
)

data class TodoEdit(
    val title: String,
    val dueDateKey: String?,
    val dueTime: String?,
    val folderId: String?,
    val folderName: String?,
    val recurrence: Change<RecurrenceRule> = Change.Keep,
    val reminderEveryMinutes: Change<Int> = Change.Keep,
    val reminderUntil: Change<Long> = Change.Keep,
    val priority: String? = null,
)

sealed interface DeleteOutcome {
    data class Deleted(val todoId: String) : DeleteOutcome

    /** A series: the caller asks "this day, this and future, or all" first (RecurringDeleteModal). */
    data class NeedsScope(val masterId: String, val occurrenceDateKey: String, val title: String) : DeleteOutcome
}

/**
 * The server's todo rules (convex/todos.ts), run on the phone. Each action is one Room
 * transaction that writes the todo, the completion event it derives and the history row;
 * after it commits, the reminder layer re-plans the todos it touched. A todo that's written back is
 * read inside that transaction, or a change that synced in between would be overwritten.
 */
class TodoActions(
    private val db: OmanoteDb,
    private val repos: Repositories,
    val clock: Clock,
    private val reminders: ReminderSync,
) {
    /** A todo by id, deleted or not. */
    suspend fun todo(id: String): Todo? = load(id)

    private fun today() = toDateKey(clock.now(), clock.zone)

    private suspend fun <R> write(touched: (R) -> Collection<String>, block: suspend () -> R): R {
        val result = db.transaction { block() }
        reminders.sync(touched(result))
        return result
    }

    private suspend fun load(id: String): Todo? = db.todos().get(id)?.row

    /** For FolderActions: its writes move or delete todos too, so their reminders need re-planning. */
    suspend fun notifyChanged(todoIds: Collection<String>) = reminders.sync(todoIds)

    // ------------------------------------------------------------------ create / update

    suspend fun create(input: NewTodo): Todo {
        validate(input.recurrence, input.reminderEveryMinutes, input.reminderUntil)
        return write({ listOf(it.id) }) {
            val now = clock.now()
            var due = input.dueDateKey?.trim()?.ifEmpty { null } ?: today()
            input.recurrence?.let { rule ->
                // The master's dueDateKey always tracks its current/next occurrence.
                due = nextOccurrenceOnOrAfter(rule, rule.anchorDateKey) ?: throw ActionError("Recurrence rule yields no occurrences")
            }
            val folder = resolveFolder(input.folderId, input.folderName)
            val todo = repos.todos.upsert(
                Todo(
                    id = input.id ?: randomId(),
                    title = input.title,
                    dueDateKey = due,
                    dueTime = input.dueTime?.trim()?.ifEmpty { null },
                    priority = input.priority,
                    status = "open",
                    createdAt = input.createdAt ?: now,
                    createdDateKey = input.createdDateKey,
                    folderId = folder.id,
                    folderName = folder.name,
                    recurrence = input.recurrence,
                    reminderEveryMinutes = input.reminderEveryMinutes,
                    reminderUntil = capReminderUntil(input.reminderUntil, now),
                    clientKey = input.clientKey,
                    pageId = input.pageId,
                ),
            )
            record("created", todo.id, todo.title, timestamp = now)
            todo
        }
    }

    suspend fun update(id: String, edit: TodoEdit) {
        val target = parseVirtualOccurrenceId(id)?.first ?: id
        write({ listOf(target) }) {
            val todo = load(target) ?: throw ActionError("Todo not found")
            val now = clock.now()
            val recurrence = edit.recurrence.resolve(todo.recurrence) { it }
            val every = edit.reminderEveryMinutes.resolve(todo.reminderEveryMinutes) { it }
            val until = edit.reminderUntil.resolve(todo.reminderUntil) { capReminderUntil(it, now) }
            validate(recurrence, every, until)
            var due = edit.dueDateKey?.trim()?.ifEmpty { null } ?: today()
            recurrence?.let { rule ->
                val first = nextOccurrenceOnOrAfter(rule, rule.anchorDateKey) ?: throw ActionError("Recurrence rule yields no occurrences")
                due = previousOccurrenceOnOrBefore(rule, today()) ?: first
            }
            val folder = if (edit.folderId == null && edit.folderName == null) {
                resolveFolder(todo.folderId?.takeIf { live(it) }, todo.folderName)
            } else {
                resolveFolder(edit.folderId, edit.folderName ?: todo.folderName)
            }
            val dueTime = edit.dueTime?.trim()?.ifEmpty { null }
            repos.todos.upsert(
                todo.copy(
                    title = edit.title,
                    dueDateKey = due,
                    dueTime = dueTime,
                    priority = edit.priority ?: todo.priority,
                    folderId = folder.id,
                    folderName = folder.name,
                    recurrence = recurrence,
                    reminderEveryMinutes = every,
                    reminderUntil = until,
                    reminderFiredAt = null,
                ),
            )
            val doneAt = todo.completedAt
            if (todo.status == "done" && doneAt != null && !tickedItself(todo)) {
                syncDerivedEvent(target, edit.title, null, null, doneAt, deleted = todo.deletedAt != null)
            }
            val diff = buildJsonObject {
                put("todoId", JsonPrimitive(target))
                put("title", JsonPrimitive(edit.title))
                put("dueDateKey", JsonPrimitive(due))
                dueTime?.let { put("dueTime", JsonPrimitive(it)) }
                put("folderId", JsonPrimitive(folder.id))
            }
            record("edited", target, edit.title, diff = diff.toString(), timestamp = clock.now())
        }
    }

    // ------------------------------------------------------------------ toggle

    /** Ticks or unticks a todo. Accepts virtual occurrence ids (`master::date`) and completion rows. */
    suspend fun toggle(id: String) {
        val virtual = parseVirtualOccurrenceId(id)
        val seen = load(virtual?.first ?: id) ?: return
        if (virtual == null && seen.recurringSourceId != null && seen.status == "done" && seen.deletedAt == null) {
            uncompleteOccurrence(seen.id)
            return
        }
        if (seen.recurrence != null && seen.status == "open" && seen.deletedAt == null) {
            val date = virtual?.second ?: getLiveOccurrenceDateKey(seen, today()) ?: return
            completeOccurrence(seen.id, date)
            return
        }
        write({ listOf(seen.id) }) {
            val todo = load(seen.id) ?: return@write
            val now = clock.now()
            // What the tap asked for: a tick that has just arrived from another device isn't undone by it.
            val completed = seen.status != "done"
            if (completed == (todo.status == "done")) return@write
            val completedAt = if (completed) now else null
            repos.todos.upsert(todo.copy(status = if (completed) "done" else "open", completedAt = completedAt))
            syncDerivedEvent(
                todo.id,
                todo.title,
                eventLabel = if (completed) conjugateTitleToPastTense(todo.title) else null,
                eventDateKey = if (completed) toDateKey(now, clock.zone) else null,
                completedAt = completedAt ?: todo.completedAt ?: now,
                deleted = !completed || todo.deletedAt != null,
            )
            val diff = buildJsonObject { put("status", JsonPrimitive(if (completed) "done" else "open")) }
            record(if (completed) "completed" else "edited", todo.id, todo.title, diff = diff.toString(), timestamp = now)
        }
    }

    // ------------------------------------------------------------------ delete / restore

    suspend fun delete(id: String): DeleteOutcome {
        val virtual = parseVirtualOccurrenceId(id)
        val todo = load(virtual?.first ?: id) ?: return DeleteOutcome.Deleted(id)
        if (todo.recurrence != null) {
            val date = virtual?.second ?: getLiveOccurrenceDateKey(todo, today()) ?: todo.dueDateKey ?: today()
            return DeleteOutcome.NeedsScope(todo.id, date, todo.title)
        }
        write({ listOf(todo.id) }) { softDelete(load(todo.id) ?: return@write, clock.now()) }
        return DeleteOutcome.Deleted(todo.id)
    }

    suspend fun restore(id: String) {
        write({ listOf(id) }) {
            val todo = load(id) ?: throw ActionError("Todo not found")
            val now = clock.now()
            repos.todos.upsert(todo.copy(deletedAt = null))
            val doneAt = todo.completedAt
            if (todo.status == "done" && doneAt != null && !tickedItself(todo)) {
                syncDerivedEvent(id, todo.title, null, null, doneAt, deleted = false)
            }
            record("edited", id, todo.title, timestamp = now)
        }
    }

    // ------------------------------------------------------------------ recurring series

    /**
     * `completeOccurrenceForMaster`: the occurrence becomes a plain done todo copied from the
     * master, and the master rolls forward to its next occurrence (or closes). Idempotent per
     * date: a live completion is returned as is, a deleted one is revived.
     */
    suspend fun completeOccurrence(masterId: String, occurrenceDateKey: String, completedAt: Long = clock.now()): String {
        return write({ listOf(masterId, it) }) {
            val master = load(masterId)?.takeIf { it.deletedAt == null } ?: throw ActionError("Todo not found")
            val rule = master.recurrence ?: throw ActionError("Todo is not recurring")
            if (!occursOnDateKey(rule, occurrenceDateKey)) throw ActionError("Date is not an occurrence of this series")
            val existing = db.todos().completionFor(masterId, occurrenceDateKey)?.row
            if (existing != null && existing.deletedAt == null) return@write existing.id
            val clone = if (existing != null) {
                repos.todos.upsert(existing.copy(deletedAt = null, status = "done", completedAt = completedAt))
            } else {
                repos.todos.upsert(
                    Todo(
                        id = randomId(),
                        title = master.title,
                        notes = master.notes,
                        createdDateKey = occurrenceDateKey,
                        dueDateKey = occurrenceDateKey,
                        dueTime = master.dueTime,
                        priority = master.priority,
                        status = "done",
                        completedAt = completedAt,
                        recurringSourceId = master.id,
                        folderId = master.folderId,
                        folderName = master.folderName,
                        createdAt = clock.now(),
                    ),
                )
            }
            // The event goes on the day it was ticked, which for a late tick is not the occurrence's day.
            syncDerivedEvent(clone.id, master.title, conjugateTitleToPastTense(master.title), toDateKey(completedAt, clock.zone), completedAt, deleted = false)
            record("completed", clone.id, master.title, timestamp = completedAt)
            // `rollMasterForward`
            val next = nextOccurrenceOnOrAfter(rule, addDaysToDateKey(occurrenceDateKey, 1))
            if (next == null) {
                repos.todos.upsert(master.copy(status = "done", completedAt = completedAt))
            } else {
                repos.todos.upsert(master.copy(dueDateKey = next, reminderFiredAt = null))
            }
            clone.id
        }
    }

    /** `uncompleteRecurringOccurrence`: hides the completion and reopens the master at that date when it is earlier. */
    private suspend fun uncompleteOccurrence(completionId: String) {
        val masterId = load(completionId)?.recurringSourceId ?: throw ActionError("Todo is not a recurring occurrence")
        write({ listOf(completionId, masterId) }) {
            val clone = load(completionId)?.takeIf { it.deletedAt == null } ?: return@write
            val now = clock.now()
            repos.todos.upsert(clone.copy(deletedAt = now))
            syncDerivedEvent(clone.id, clone.title, null, null, clone.completedAt ?: now, deleted = true)
            val master = load(masterId)
            val date = clone.dueDateKey
            val masterDue = master?.dueDateKey
            if (master != null && master.deletedAt == null && master.recurrence != null && date != null &&
                (master.status == "done" || masterDue == null || date < masterDue)
            ) {
                repos.todos.upsert(master.copy(status = "open", completedAt = null, dueDateKey = date, reminderFiredAt = null))
            }
            record("edited", clone.id, clone.title, timestamp = now)
        }
    }

    /** "This day" from the recurring delete prompt: the date becomes an exception. */
    suspend fun deleteOccurrence(masterId: String, occurrenceDateKey: String) {
        write({ listOf(masterId) }) {
            val master = liveSeries(masterId)
            val rule = master.recurrence!!
            val exceptions = LinkedHashSet(rule.exceptions.orEmpty()).apply { add(occurrenceDateKey) }.toList()
            reprojectMaster(master, rule.copy(exceptions = exceptions))
            val clone = db.todos().completionFor(masterId, occurrenceDateKey)?.row
            if (clone != null && clone.deletedAt == null) softDelete(clone, clock.now())
        }
    }

    /** "This and future": the series ends the day before `fromDateKey`, or goes entirely when nothing is left. */
    suspend fun truncateSeries(masterId: String, fromDateKey: String) {
        write({ listOf(masterId) }) {
            val master = liveSeries(masterId)
            val rule = master.recurrence!!
            val until = addDaysToDateKey(fromDateKey, -1)
            if (until < rule.anchorDateKey) {
                softDelete(master, clock.now())
            } else {
                reprojectMaster(master, rule.copy(count = null, untilDateKey = until))
            }
        }
    }

    /** "All": the master goes; its completions stay as the record of what was done. */
    suspend fun deleteSeries(masterId: String) {
        write({ listOf(masterId) }) { softDelete(load(masterId) ?: throw ActionError("Todo not found"), clock.now()) }
    }

    private suspend fun liveSeries(id: String): Todo =
        load(id)?.takeIf { it.deletedAt == null && it.recurrence != null } ?: throw ActionError("Todo not found")

    /** Undo for [deleteOccurrence], [truncateSeries] and [deleteSeries]: the series is as [before] again, and what else changed since stays. */
    suspend fun undoSeriesDelete(before: Todo) {
        if (load(before.id)?.deletedAt != null) restore(before.id)
        write({ listOf(before.id) }) {
            val back = load(before.id) ?: return@write
            repos.todos.upsert(back.copy(recurrence = before.recurrence, dueDateKey = before.dueDateKey, status = before.status, completedAt = before.completedAt, reminderFiredAt = before.reminderFiredAt))
        }
    }

    /** `reprojectMasterForRule`: point the master at the earliest occurrence the new rule still has. */
    private suspend fun reprojectMaster(master: Todo, newRule: RecurrenceRule) {
        val from = master.dueDateKey ?: newRule.anchorDateKey
        val newDue = nextOccurrenceOnOrAfter(newRule, from)
        if (newDue == null) {
            repos.todos.upsert(master.copy(recurrence = newRule, status = "done", completedAt = clock.now()))
        } else {
            repos.todos.upsert(master.copy(recurrence = newRule, dueDateKey = newDue, status = "open", completedAt = null, reminderFiredAt = null))
        }
    }

    // ------------------------------------------------------------------ reminders

    /** The zone this todo's date and time are in: a meeting's is its calendar's. */
    suspend fun zoneOf(id: String): java.time.ZoneId = db.zoneOf(id, clock.zone)

    /** `snoozeTodo`: due again `minutes` from now, in the todo's own zone. Not for a series or a repeating reminder. */
    suspend fun snooze(id: String, minutes: Int) {
        write({ listOf(id) }) {
            val todo = load(id) ?: throw ActionError("Todo not found")
            if (todo.recurrence != null || todo.reminderEveryMinutes != null) throw ActionError("Cannot snooze a recurring todo")
            val now = clock.now()
            val next = Instant.ofEpochMilli(now + minutes * 60_000L).atZone(db.zoneOf(id, clock.zone))
            repos.todos.upsert(todo.copy(dueDateKey = toDateKey(next.toLocalDate()), dueTime = "%02d:%02d".format(next.hour, next.minute), reminderFiredAt = null))
            // Being reminded later doesn't move the meeting in Google.
            for (link in db.calendar().byItem(id).map { it.row }) if (link.fromGoogle && link.deletedAt == null) {
                repos.calendarLinks.upsert(link.copy(sent = link.sent.copy(date = toDateKey(next.toLocalDate()), time = "%02d:%02d".format(next.hour, next.minute))))
            }
            val diff = buildJsonObject { put("minutes", JsonPrimitive(minutes)) }
            record("snoozed", id, todo.title, diff = diff.toString(), timestamp = now)
        }
    }

    /** `markFired`: the reminder went off. */
    suspend fun markFired(id: String) {
        write({ listOf(id) }) {
            val todo = load(id) ?: throw ActionError("Todo not found")
            val now = clock.now()
            repos.todos.upsert(todo.copy(reminderFiredAt = now))
            record("fired", id, todo.title, timestamp = now)
        }
    }

    /** Dismiss on a reminder notification: recorded, nothing else changes (a repeating reminder keeps going). */
    suspend fun dismiss(id: String) {
        val todo = load(id) ?: throw ActionError("Todo not found")
        db.transaction { record("dismissed", id, todo.title, timestamp = clock.now()) }
    }

    // ------------------------------------------------------------------ shared rules

    /** A meeting that ticked itself when it ended logs no event: nobody did it. */
    private suspend fun tickedItself(todo: Todo) = db.calendar().byItem(todo.id).any { todo.tickedItself(it.row) }

    /** `softDeleteTodo`: hide the row, its completion event, and record a restorable deletion. Call inside a transaction. */
    internal suspend fun softDelete(todo: Todo, timestamp: Long) {
        repos.todos.upsert(todo.copy(deletedAt = timestamp))
        val doneAt = todo.completedAt
        if (todo.status == "done" && doneAt != null) {
            syncDerivedEvent(todo.id, todo.title, null, null, doneAt, deleted = true)
        }
        record("deleted", todo.id, todo.title, restorable = timestamp - todo.createdAt <= RESTORABLE_WINDOW_MS, timestamp = timestamp)
    }

    /** `syncDerivedEventEntryForTodo`: the one event a completion logs, kept in step with the todo. */
    internal suspend fun syncDerivedEvent(todoId: String, title: String, eventLabel: String?, eventDateKey: String?, completedAt: Long, deleted: Boolean) {
        val existing = db.events().bySourceTodo(todoId)?.row
        val dateKey = eventDateKey ?: toDateKey(completedAt, clock.zone)
        if (existing != null) {
            repos.events.upsert(
                existing.copy(
                    label = eventLabel ?: existing.label,
                    // A completion records that it was done; the todo's notes stay on the todo.
                    notes = null,
                    loggedAt = completedAt,
                    createdDateKey = dateKey,
                    deletedAt = if (deleted) clock.now() else null,
                ),
            )
            return
        }
        if (deleted) return
        repos.events.upsert(
            EventEntry(
                id = randomId(),
                label = eventLabel ?: title,
                loggedAt = completedAt,
                sourceType = "todo_completed",
                sourceTodoId = todoId,
                createdDateKey = dateKey,
                createdAt = completedAt,
            ),
        )
    }

    internal suspend fun record(action: String, itemId: String, itemTitle: String, diff: String? = null, restorable: Boolean = false, timestamp: Long) {
        repos.history.add(HistoryItem(id = randomId(), module = "todo", action = action, itemId = itemId, itemTitle = itemTitle, diff = diff, restorable = restorable, timestamp = timestamp))
    }

    private suspend fun live(folderId: String): Boolean = db.todoFolders().get(folderId)?.row?.let { it.deletedAt == null } == true

    /** `resolveTodoFolder`: by id, else by name (case-insensitive, trimmed), else a new folder. Call inside a transaction. */
    suspend fun resolveFolder(folderId: String?, folderName: String?): TodoFolder {
        if (folderId != null) {
            val folder = db.todoFolders().get(folderId)?.row
            if (folder == null || folder.deletedAt != null) throw ActionError("Folder not found")
            return folder
        }
        val name = (folderName ?: DEFAULT_TODO_FOLDER_NAME).trim().ifEmpty { DEFAULT_TODO_FOLDER_NAME }
        val existing = findFolderByName(name)
        if (existing != null) return repos.todoFolders.upsert(existing)
        return repos.todoFolders.upsert(TodoFolder(id = randomId(), name = name, createdAt = clock.now()))
    }

    internal suspend fun findFolderByName(name: String): TodoFolder? {
        val lower = name.trim().lowercase()
        if (lower.isEmpty()) return null
        return db.todoFolders().all().map { it.row }.firstOrNull { it.deletedAt == null && it.name.trim().lowercase() == lower }
    }

    private fun validate(rule: RecurrenceRule?, every: Int?, until: Long?) {
        if (rule != null && !isValidRecurrenceRule(rule)) throw ActionError("Invalid recurrence rule")
        if (every == null && until == null) return
        if (every == null || until == null || every < 1 || every > MAX_REMINDER_EVERY_MINUTES || until <= 0) {
            throw ActionError("Invalid repeating reminder")
        }
    }

    private fun <T, R> Change<T>.resolve(current: R?, set: (T) -> R?): R? = when (this) {
        Change.Keep -> current
        Change.Clear -> null
        is Change.Set -> set(value)
    }

    companion object {
        const val DEFAULT_TODO_FOLDER_NAME = "Others"
        const val RESTORABLE_WINDOW_MS = 30L * 24 * 60 * 60 * 1000
        const val MAX_REMINDER_EVERY_MINUTES = 24 * 60
        const val MAX_REMINDER_SPAN_MS = 7L * 24 * 60 * 60 * 1000

        /** Pulls an end date further out than 7 days back to it. */
        fun capReminderUntil(until: Long?, now: Long): Long? = until?.let { minOf(it, now + MAX_REMINDER_SPAN_MS) }
    }
}
