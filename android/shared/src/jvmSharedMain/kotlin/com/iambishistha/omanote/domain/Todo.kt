package com.iambishistha.omanote.domain

import kotlinx.serialization.Serializable

/**
 * A todo as the domain logic sees it: the web's `TodoItem` (packages/shared/src/domain.ts)
 * minus client-only fields. The Room entity maps to and from this.
 */
@Serializable
data class Todo(
    val id: String,
    val clientKey: String? = null,
    val title: String = "",
    val notes: String? = null,
    val dueDateKey: String? = null,
    val dueTime: String? = null,
    val priority: String = "normal",
    val status: String = "open",
    val completedAt: Long? = null,
    val deletedAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val createdDateKey: String = "",
    val sourceNoteId: String? = null,
    val reminderFiredAt: Long? = null,
    val folderId: String? = null,
    val folderName: String? = null,
    val pageId: String? = null,
    val recurrence: RecurrenceRule? = null,
    val recurringSourceId: String? = null,
    val reminderEveryMinutes: Int? = null,
    val reminderUntil: Long? = null,
)
