package com.iambishistha.omanote.ui.components

import android.util.Log

/** What a failed save says when there's nothing more useful to tell the person. */
const val SAVE_FAILED = "Couldn't save that. Try again."

/** A repeat that never comes round: trying again won't help, so say what to change. */
private const val REPEAT_FAILED = "That repeat doesn't work. Try another, like every Monday."

/** The few failures a person can fix themselves, in their words. */
private val FOR_PEOPLE = mapOf(
    "Folder already exists" to "You already have a folder called that.",
    "Folder name is required" to "Give the folder a name.",
    "Category name is required" to "Give the folder a name.",
    "Folder name is too long" to "That name is too long.",
    "Recurrence rule yields no occurrences" to REPEAT_FAILED,
    "Invalid recurrence rule" to REPEAT_FAILED,
    "Invalid repeating reminder" to REPEAT_FAILED,
)

/**
 * What to show for a failed action: a plain line for the failures a person can fix (a folder name
 * that's taken, empty or too long; a reserved name), else [SAVE_FAILED]. The code's own message
 * goes to Logcat only: the crash log records crashes, and Settings shows its date as the last crash.
 */
fun friendlyError(e: Throwable): String {
    val message = e.message.orEmpty()
    FOR_PEOPLE[message]?.let { return it }
    if (message.endsWith(" is reserved")) return "${message.removeSuffix(" is reserved")} is already used by omanote. Choose another name."
    Log.w("omanote", "Action failed", e)
    return SAVE_FAILED
}
