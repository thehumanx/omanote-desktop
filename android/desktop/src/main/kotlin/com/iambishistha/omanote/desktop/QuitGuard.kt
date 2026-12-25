package com.iambishistha.omanote.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Closing omanote with something typed that can't be saved (a note over the limit, a full disk) could
 * lose it: the first close says so and omanote stays open. A second one soon after leaves anyway.
 */
class QuitGuard(
    /** Saves what's open; why something couldn't be saved, or null. */
    private val save: suspend () -> String?,
    private val say: (String) -> Unit,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var warnedAt: Long? = null

    /** Whether to close now. A save that hangs or breaks doesn't keep the window open. */
    suspend fun mayClose(): Boolean {
        val why = try {
            withTimeoutOrNull(SAVE_WAIT_MS) { save() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            System.err.println("omanote: saving before closing failed: ${e::class.java.name}")
            null
        } ?: return true
        if (warnedAt?.let { nowMs() - it < ASK_AGAIN_MS } == true) return true
        warnedAt = nowMs()
        say("$why Or close omanote again to leave anyway.")
        return false
    }

    private companion object {
        const val SAVE_WAIT_MS = 3_000L
        const val ASK_AGAIN_MS = 20_000L
    }
}
