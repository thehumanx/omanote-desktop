package com.iambishistha.omanote.data.files

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** What becomes of files shared from another app (spec 2026-12-24-file-sending, rule 5). */
enum class ShareOutcome { SEND, WAIT, ASK_TO_PICK }

fun shareOutcome(connected: Boolean, lastingAccess: Boolean): ShareOutcome = when {
    connected -> ShareOutcome.SEND
    lastingAccess -> ShareOutcome.WAIT
    else -> ShareOutcome.ASK_TO_PICK
}

/**
 * Shares [count] files with the device [to], called [name]: gives it [lookForMs] to connect, then calls [send] unless
 * the files would be unreadable by the time it does. [say] tells the person.
 */
suspend fun shareFiles(count: Int, lastingAccess: Boolean, to: String, connected: StateFlow<Set<String>>, name: String, lookForMs: Long = 10_000, say: (String) -> Unit, send: suspend () -> Unit): ShareOutcome {
    if (to !in connected.value) {
        say("Looking for $name…")
        withTimeoutOrNull(lookForMs) { connected.first { to in it } }
    }
    return shareOutcome(to in connected.value, lastingAccess).also {
        if (it != ShareOutcome.ASK_TO_PICK) send()
        say(when (it) {
            ShareOutcome.SEND -> if (count == 1) "Sending 1 file" else "Sending $count files"
            ShareOutcome.WAIT -> "Waiting for $name"
            ShareOutcome.ASK_TO_PICK -> "${name.replaceFirstChar { c -> c.uppercase() }} isn't connected. Pick these files in omanote to send them later."
        })
    }
}
