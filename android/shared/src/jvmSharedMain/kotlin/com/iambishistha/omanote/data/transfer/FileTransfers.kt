package com.iambishistha.omanote.data.transfer

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.sync.FEATURE_FILES
import com.iambishistha.omanote.data.sync.FrameChannel
import com.iambishistha.omanote.data.sync.LINE_FILES
import com.iambishistha.omanote.data.sync.LineHello
import com.iambishistha.omanote.data.sync.ProtocolJson
import com.iambishistha.omanote.domain.SentFile
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** How a connected device can be reached for files. Only the side that dialled the sync line dials this one too. */
interface FileLink {
    val dials: Boolean
    /** A new connection to the device, or null when it can't be reached. */
    suspend fun dial(): FrameChannel?
    /** Asks the other side to dial. */
    suspend fun ask()
}

/**
 * Moves files whenever a paired device is connected (spec 2026-12-24-file-sending): opens a [FileLine]
 * when there's a file to fetch or the other side asks, and lets it close once there's nothing to do.
 */
class FileTransfers(
    private val db: OmanoteDb,
    private val repos: Repositories,
    private val access: FileAccess,
    private val inbox: FileInbox,
    private val clock: () -> Long,
) {
    private val lines = ConcurrentHashMap<String, FileLine>()
    private val shown = ConcurrentHashMap<FileLine, Map<String, FileProgress>>()
    /** Per device: something may have changed, look for work. */
    private val looks = ConcurrentHashMap<String, Channel<Unit>>()
    /** Devices that asked this side to dial. */
    private val asked: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val settled = ConcurrentHashMap<String, MutableMap<String, Settled>>()

    private val _progress = MutableStateFlow<Map<String, FileProgress>>(emptyMap())
    /** The files moving right now, by file id. */
    val progress: StateFlow<Map<String, FileProgress>> = _progress.asStateFlow()

    private val _moving = MutableStateFlow(false)
    /** A file line is open, in either direction: files are moving, or are about to. */
    val moving: StateFlow<Boolean> = _moving.asStateFlow()

    private val _canTake = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    /** Whether each device seen since the app started knows files. */
    val canTake: StateFlow<Map<String, Boolean>> = _canTake.asStateFlow()

    /** Null when it hasn't connected since the app started. */
    fun peerCanTakeFiles(deviceId: String): Boolean? = _canTake.value[deviceId]

    /** What [peerId] said it can do. */
    fun met(peerId: String, features: List<String>) = _canTake.update { it + (peerId to (FEATURE_FILES in features)) }

    /** The other side wants the file line dialled. */
    fun requested(peerId: String) { asked += peerId; look(peerId) }

    fun look(peerId: String) { signal(peerId).trySend(Unit) }

    /** The folder for received files was changed. */
    fun lookAgain() = looks.keys.forEach(::look)

    private fun signal(peerId: String) = looks.getOrPut(peerId) { Channel(Channel.CONFLATED) }
    private fun settledFor(peerId: String) = settled.getOrPut(peerId) { ConcurrentHashMap() }
    private suspend fun toFetch(peerId: String) = filesToAskFor(db, inbox, repos.sync.deviceId(), peerId, settledFor(peerId))

    /** Runs for as long as [peerId] is connected. */
    suspend fun attend(peerId: String, link: FileLink) = coroutineScope {
        launch { db.files().observeLive().collect { look(peerId) } }
        val changed = signal(peerId)
        var dialled: Job? = null
        /** Lines in a row that brought nothing, so a line that keeps failing isn't dialled in a tight loop. */
        var fruitless = 0
        var trying = false
        while (true) {
            if (trying) withTimeoutOrNull(RETRY_MS) { changed.receive() } else changed.receive()
            val line = lines[peerId]
            if (line != null) { asked -= peerId; line.wake(); trying = false; continue }
            if (dialled?.isActive == true) continue
            tidy(peerId)
            trying = peerId in asked || toFetch(peerId).isNotEmpty()
            if (!trying) { fruitless = 0; continue }
            if (fruitless > 1) delay(minOf(500L shl minOf(fruitless - 2, 6), MAX_WAIT_MS))
            if (!link.dials) { fruitless++; link.ask(); continue }
            asked -= peerId
            dialled = launch {
                // Not cancellable: a connection made just as this ends would never be closed.
                val channel = withContext(NonCancellable) { runCatching { link.dial() }.getOrNull() }
                val arrived = try {
                    ensureActive()
                    if (channel == null) 0 else {
                        channel.send(ProtocolJson.encodeToString(LineHello.serializer(), LineHello(LINE_FILES, repos.sync.deviceId())).toByteArray())
                        runLine(peerId, channel)
                    }
                } catch (_: java.io.IOException) {
                    0
                } finally {
                    channel?.close()
                }
                fruitless = if (arrived > 0) 0 else fruitless + 1
                // Unless it couldn't connect at all: that waits for the retry.
                if (channel != null) look(peerId)
            }
        }
    }

    /** A file line the other side dialled; its hello is still to read. */
    suspend fun accept(channel: FrameChannel, peerId: String) {
        val hello = channel.receive()?.let { runCatching { ProtocolJson.decodeFromString(LineHello.serializer(), it.decodeToString()) }.getOrNull() }
        if (hello?.deviceId != peerId) return channel.close()
        try { runLine(peerId, channel) } finally { channel.close(); look(peerId) }
    }

    /** Returns how many files arrived, either way. */
    private suspend fun runLine(peerId: String, channel: FrameChannel): Int = coroutineScope {
        val line = FileLine(channel, peerId, repos, db, access, inbox, clock, settledFor(peerId))
        // A newer line replaces an older one: that one has likely dropped.
        lines.put(peerId, line)?.close()
        val follow = launch { line.progress.collect { shown[line] = it; publish() } }
        publish()
        try {
            line.run()
        } finally {
            follow.cancel()
            withContext(NonCancellable) { follow.join() }
            lines.remove(peerId, line)
            shown.remove(line)
            publish()
        }
        line.arrived
    }

    private fun publish() = synchronized(shown) {
        _progress.value = shown.values.fold(emptyMap()) { all, some -> all + some }
        _moving.value = lines.isNotEmpty()
    }

    /** Clears up after files cancelled or removed while apart: their parts, and the notes about them. */
    suspend fun tidy(peerId: String) {
        val self = repos.sync.deviceId()
        for (t in db.files().transfersWith(peerId)) {
            val file = repos.files.get(t.fileId)
            if (file != null && file.state == SentFile.OPEN && file.deletedAt == null) continue
            if (file?.toDevice == self) runCatching { inbox.discard(file) }
            db.files().deleteTransfers(listOf(t.fileId))
        }
    }

    private companion object {
        const val RETRY_MS = 5_000L
        const val MAX_WAIT_MS = 30_000L
    }
}
