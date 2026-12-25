package com.iambishistha.omanote.desktop.inbox

import com.iambishistha.omanote.data.inbox.Inbox
import com.iambishistha.omanote.data.inbox.InboxFolders
import com.iambishistha.omanote.data.inbox.InboxSave
import com.iambishistha.omanote.desktop.defaultDataDir
import com.iambishistha.omanote.desktop.exitNow
import com.iambishistha.omanote.desktop.restoreJarDates
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The extension's id in the Chrome Web Store, and the one it's published under for Firefox. */
const val CHROME_EXTENSION = "foafmfgfdbdiiggmmfdoalgpfhkejbjn"
const val FIREFOX_EXTENSION = "omanote@iambishistha.com"

/** Browsers start omanote with who's asking: Chrome's kind with the extension's address, Firefox's with its id. */
fun startedByBrowser(args: Array<String>): Boolean = args.any { it.startsWith("chrome-extension://") || it == FIREFOX_EXTENSION }

@Serializable private data class Ask(val v: Int, val kind: String, val save: InboxSave? = null)
@Serializable private data class Taken(val v: Int, val ok: Boolean, val folders: InboxFolders?)

private val asked = Json { ignoreUnknownKeys = true }
private val answered = Json { encodeDefaults = false }
private const val MAX_MESSAGE = 8 * 1024 * 1024

/**
 * omanote started by a browser takes the one save and ends: no window, no database (spec
 * 2026-12-24-extension-to-app). A browser stops listening at anything on standard output that isn't
 * a message, so whatever a library prints goes to the error stream.
 */
fun helperMain(): Nothing {
    val out = System.out
    System.setOut(System.err)
    runCatching { answer(System.`in`, out, Inbox(defaultDataDir())) }
    out.flush()
    restoreJarDates()
    exitNow(0)
    error("ended")
}

/** Reads one message and answers it. Both ways: its length in four bytes, then JSON. */
fun answer(input: InputStream, output: OutputStream, inbox: Inbox) {
    val ask = runCatching { message(input)?.let { asked.decodeFromString(Ask.serializer(), it) } }.getOrNull()
    val save = ask?.save
    val reply = when {
        ask?.kind == "hello" -> taken(inbox)
        ask?.kind == "save" && save != null && save.problem() == null -> if (runCatching { inbox.put(save) }.isSuccess) taken(inbox) else refused("cant-write")
        else -> refused("bad-message")
    }.toByteArray()
    output.write(ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(reply.size).array())
    output.write(reply)
    output.flush()
}

private fun message(input: InputStream): String? {
    val length = input.readNBytes(4).takeIf { it.size == 4 }?.let { ByteBuffer.wrap(it).order(ByteOrder.nativeOrder()).getInt() } ?: return null
    if (length !in 1..MAX_MESSAGE) return null
    return input.readNBytes(length).takeIf { it.size == length }?.decodeToString()
}

private fun taken(inbox: Inbox) = answered.encodeToString(Taken.serializer(), Taken(1, true, inbox.folders()))
private fun refused(why: String) = """{"v":1,"ok":false,"error":"$why"}"""
