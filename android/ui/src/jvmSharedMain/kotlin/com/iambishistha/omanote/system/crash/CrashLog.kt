package com.iambishistha.omanote.system.crash

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * A crash log kept on the phone only (there's no server to send it to). Each uncaught exception
 * is appended with the time and app version; Settings lets the user copy it and send it themselves.
 * Only the newest entries that fit in [maxBytes] are kept.
 */
class CrashLog(dir: File, private val version: String, private val clock: () -> Long = System::currentTimeMillis, private val maxBytes: Int = 64 * 1024) {
    private val file = File(dir, "crash.log")
    private val stamp = File(dir, "crash.last")

    /** Wraps the platform's handler: write the crash, then let it crash as it would have. */
    fun handler(previous: Thread.UncaughtExceptionHandler?): Thread.UncaughtExceptionHandler = Thread.UncaughtExceptionHandler { thread, error ->
        runCatching { write(thread, error) }
        previous?.uncaughtException(thread, error)
    }

    private fun write(thread: Thread, error: Throwable) {
        val now = clock()
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val entry = "--- ${java.time.Instant.ofEpochMilli(now)} · omanote $version · thread ${thread.name}\n$trace\n"
        // Drop the oldest whole entries to fit; a single entry too big for the log keeps its start (the message and top frames).
        val entries = ((if (file.exists()) file.readText() else "").split(Regex("(?=^--- )", RegexOption.MULTILINE)).filter { it.isNotBlank() } + entry).toMutableList()
        while (entries.size > 1 && entries.sumOf { it.length } > maxBytes) entries.removeAt(0)
        file.writeText(entries.joinToString("").take(maxBytes))
        stamp.writeText(now.toString())
    }

    fun read(): String? = file.takeIf { it.exists() }?.readText()?.ifBlank { null }

    fun lastCrashAt(): Long? = stamp.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()

    fun clear() {
        file.delete()
        stamp.delete()
    }
}
