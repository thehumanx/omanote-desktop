package com.iambishistha.omanote.data.transfer

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.sync.FrameChannel
import com.iambishistha.omanote.domain.SentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** How far a file on its way has got. [total] is null when its size isn't known. */
data class FileProgress(val fileId: String, val done: Long, val total: Long?, val bytesPerSecond: Long?)

/** A file that was asked for and couldn't come: left alone until its card changes ([updatedAt]) or, for one that didn't fit, until it does. */
data class Settled(val updatedAt: Long, val untilItFits: Boolean = false, val untilTheFolderIsBack: Boolean = false)

/** The files [peerId] sent here that are worth asking for now, oldest first. */
suspend fun filesToAskFor(db: OmanoteDb, inbox: FileInbox, self: String, peerId: String, settled: Map<String, Settled>): List<SentFile> =
    db.files().openTo(self).map { it.row }.filter { it.fromDevice == peerId }.filter { f ->
        val s = settled[f.id]
        s == null || s.updatedAt != f.updatedAt || (s.untilItFits && inbox.fits(f)) || (s.untilTheFolderIsBack && inbox.ready())
    }

private suspend fun FileInbox.fits(file: SentFile): Boolean = file.size == null || file.size - partSize(file) <= freeBytes()

/**
 * One connection that files travel on (spec 2026-12-24-file-sending). Both sides run the same code:
 * each asks for the files waiting for it, one at a time, and serves what the other asks for.
 *
 * Two rules keep it from stalling or filling memory: the coroutine that reads the line writes pieces
 * straight to disk and never sends (it would block on a full socket while the other side did the
 * same), and nothing queues pieces, so a slow disk slows the sender instead.
 */
class FileLine(
    private val channel: FrameChannel,
    private val peerId: String,
    private val repos: Repositories,
    private val db: OmanoteDb,
    private val access: FileAccess,
    private val inbox: FileInbox,
    private val clock: () -> Long,
    /** Shared by a device's lines one after another, so a new line doesn't ask for the same missing file again. */
    private val settled: MutableMap<String, Settled> = ConcurrentHashMap(),
    private val pingMs: Long = 15_000,
    private val idleMs: Long = 45_000,
) {
    private val _progress = MutableStateFlow<Map<String, FileProgress>>(emptyMap())
    val progress: StateFlow<Map<String, FileProgress>> = _progress.asStateFlow()

    private class Receiving(val file: SentFile) {
        /** Null until the other side starts: pieces before that belong to a file that was stopped. */
        var out: OutputStream? = null
        var meter: Meter? = null
        var start: FileMsg.Start? = null
        var done = 0L
        var restarts = 0
    }

    /** Guards what is being received: the reader, [wake] and [stop] all touch it. */
    private val receiving = Mutex()
    private var current: Receiving? = null
    @Volatile private var askedForNothing = false
    @Volatile private var peerIdle = false

    private val sending = Mutex()
    /** Messages for the writer; null asks it to close the line if there's still nothing to do. */
    private val outbox = Channel<FileMsg?>(Channel.UNLIMITED)
    private val wants = Channel<FileMsg.Want>(Channel.UNLIMITED)
    private val toServe = AtomicInteger()
    @Volatile private var serving: String? = null
    /** How much came out of a file that isn't the size it says. */
    private val oddSizes = HashMap<String, Long>()
    private val stopped: MutableSet<String> = ConcurrentHashMap.newKeySet()
    @Volatile private var lastHeard = System.nanoTime()
    private val closed = CompletableDeferred<Unit>()

    /** Until neither side has work, or the line drops. */
    suspend fun run() = coroutineScope {
        lastHeard = System.nanoTime()
        val jobs = listOf(part { read() }, part { write() }, part { serveAll() }, part { heartbeat() })
        try {
            receiving.withLock { if (current == null) askNext() }
            closed.await()
        } finally {
            withContext(NonCancellable) {
                // Closing is what ends a blocked read or write.
                channel.close()
                jobs.forEach { it.cancelAndJoin() }
                receiving.withLock { current?.let { pause(it) }; current = null }
                _progress.value = emptyMap()
            }
        }
    }

    /** One of the line's jobs: when it fails, the line has dropped. */
    private fun CoroutineScope.part(block: suspend () -> Unit) = launch(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            closed.complete(Unit)
        }
    }

    /** Ends [run]. */
    fun close() { closed.complete(Unit) }

    /** Files that arrived over this line, either way. */
    @Volatile var arrived = 0
        private set

    /** Something changed (a card arrived, was cancelled or removed): look again. */
    suspend fun wake() {
        serving?.let { if (!isOpen(it)) stopped += it }
        receiving.withLock {
            current?.let { if (!isOpen(it.file.id)) abandon(it) }
            if (current == null) askNext()
        }
    }

    suspend fun stop(fileId: String) {
        stopped += fileId
        receiving.withLock {
            val r = current
            if (r?.file?.id == fileId) { settle(r.file); abandon(r); askNext() }
        }
    }

    private suspend fun isOpen(id: String) = repos.files.get(id)?.let { it.state == SentFile.OPEN && it.deletedAt == null } == true

    // ---- The line -------------------------------------------------------------------------------

    private suspend fun read() {
        while (true) {
            val frame = channel.receive() ?: break
            lastHeard = System.nanoTime()
            if (frame.isEmpty()) continue
            // A message a newer app added is passed over.
            if (frame[0] == FRAME_PIECE) piece(frame) else runCatching { decodeFileMsg(frame) }.getOrNull()?.let { hear(it) }
        }
        closed.complete(Unit)
    }

    private suspend fun write() {
        for (msg in outbox) {
            if (msg != null) send(msg.frame())
            else if (nothingLeft()) { closed.complete(Unit); return }
        }
    }

    private suspend fun send(frame: ByteArray) = sending.withLock { channel.send(frame) }
    private fun say(msg: FileMsg) { outbox.trySend(msg) }

    private suspend fun heartbeat() {
        while (true) {
            delay(minOf(pingMs, idleMs / 3))
            if ((System.nanoTime() - lastHeard) / 1_000_000 > idleMs) { closed.complete(Unit); return }
            say(FileMsg.Ping)
        }
    }

    private fun nothingLeft() = current == null && askedForNothing && peerIdle && toServe.get() == 0
    private fun closeIfDone() { if (nothingLeft()) outbox.trySend(null) }

    private suspend fun hear(msg: FileMsg) {
        when (msg) {
            is FileMsg.Want -> { peerIdle = false; stopped -= msg.id; toServe.incrementAndGet(); wants.send(msg) }
            is FileMsg.Got -> { synchronized(this) { arrived++ }; arrivedThere(msg.id) }
            is FileMsg.NoRoom -> { stopped += msg.id; if (mine(msg.id) != null) mark(msg.id, FileProblem.NO_ROOM) }
            is FileMsg.Start -> onCurrent(msg.id) { begin(it, msg) }
            is FileMsg.End -> onCurrent(msg.id) { if (it.out != null) end(it, msg.size ?: it.start?.size) }
            is FileMsg.Changed -> onCurrent(msg.id) { if (it.out != null) again(it) }
            is FileMsg.Gone -> onCurrent(msg.id) { leave(it, FileProblem.MISSING, Settled(it.file.updatedAt)) }
            is FileMsg.Stop -> { stopped += msg.id; if (msg.problem != null && mine(msg.id) != null) mark(msg.id, msg.problem); onCurrent(msg.id) { settle(it.file); drop(it); askNext() } }
            FileMsg.Idle -> { peerIdle = true; closeIfDone() }
            FileMsg.Ping -> Unit
        }
    }

    private suspend fun onCurrent(id: String, then: suspend (Receiving) -> Unit) = receiving.withLock { current?.takeIf { it.file.id == id }?.let { then(it) } }

    // ---- Receiving (all under [receiving]) --------------------------------------------------------

    private suspend fun askNext() {
        for (f in filesToAskFor(db, inbox, repos.sync.deviceId(), peerId, settled)) {
            if (!inbox.ready()) { mark(f.id, FileProblem.NO_FOLDER); settled[f.id] = Settled(f.updatedAt, untilTheFolderIsBack = true); continue }
            if (!inbox.fits(f)) { mark(f.id, FileProblem.NO_ROOM); settled[f.id] = Settled(f.updatedAt, untilItFits = true); say(FileMsg.NoRoom(f.id)); continue }
            settled -= f.id
            val before = db.files().transfer(f.id, peerId)
            current = Receiving(f)
            askedForNothing = false
            say(FileMsg.Want(f.id, inbox.partSize(f), before?.sourceModifiedAt, before?.sourceSize))
            return
        }
        if (!askedForNothing) { askedForNothing = true; say(FileMsg.Idle) }
        closeIfDone()
    }

    private suspend fun begin(r: Receiving, start: FileMsg.Start) {
        r.out?.close()
        r.out = null
        // Only from the beginning, or from where the part ends: anything else would leave a hole.
        if (start.from != 0L && start.from != inbox.partSize(r.file)) return again(r)
        // The part's space is already taken, whether it's carried on with or written over.
        if (start.size != null && start.size - inbox.partSize(r.file) > inbox.freeBytes()) {
            say(FileMsg.NoRoom(r.file.id))
            return leave(r, FileProblem.NO_ROOM, Settled(r.file.updatedAt))
        }
        toDisk(r) {
            r.out = inbox.openPart(r.file, start.from)
            r.start = start
            r.done = start.from
            r.meter = Meter(r.file.id, start.size, start.from)
            db.files().upsertTransfer(FileTransferEntity(r.file.id, peerId, start.from, start.modifiedAt, start.size))
        }
    }

    private suspend fun piece(frame: ByteArray) = receiving.withLock {
        val r = current ?: return@withLock
        val out = r.out ?: return@withLock
        toDisk(r) {
            out.write(frame, 1, frame.size - 1)
            r.done += frame.size - 1
            r.meter?.moved(r.done)
        }
    }

    /** Runs [write]; when the disk refuses, this file is left and the next one tried. */
    private suspend fun toDisk(r: Receiving, write: suspend () -> Unit) {
        try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Android refuses in ways of its own, not only as an IOException. Whatever it was, the next file still comes.
            runCatching { r.out?.close() }
            r.out = null
            val left = r.start?.size?.let { it - r.done } ?: ROOM_NEEDED
            when {
                !inbox.ready() -> { say(FileMsg.Stop(r.file.id)); leave(r, FileProblem.NO_FOLDER, Settled(r.file.updatedAt, untilTheFolderIsBack = true)) }
                inbox.freeBytes() < left -> { say(FileMsg.NoRoom(r.file.id)); leave(r, FileProblem.NO_ROOM, Settled(r.file.updatedAt)) }
                else -> { say(FileMsg.Stop(r.file.id, FileProblem.REFUSED)); leave(r, FileProblem.REFUSED, Settled(r.file.updatedAt)) }
            }
        }
    }

    private suspend fun end(r: Receiving, size: Long?) {
        if (size != null && size != r.done) return again(r)
        toDisk(r) {
            r.out?.close()
            r.out = null
            // Cancelled at the last moment: the file isn't wanted any more.
            if (!isOpen(r.file.id)) { drop(r); askNext(); return@toDisk }
            val location = inbox.finish(r.file)
            val modifiedAt = access.stat(location)?.modifiedAt
            db.transaction {
                db.files().claimPlace(FilePlaceEntity(r.file.id, location, r.done, modifiedAt))
                db.files().deleteTransfers(listOf(r.file.id))
                repos.files.get(r.file.id)?.let { repos.files.upsert(it.copy(state = SentFile.DELIVERED, size = r.done)) }
            }
            say(FileMsg.Got(r.file.id))
            synchronized(this) { arrived++ }
            forgetProgress(r.file.id)
            current = null
            askNext()
        }
    }

    /** The original changed under us: from the beginning, but not for ever (a recording still being made). */
    private suspend fun again(r: Receiving) {
        r.out?.close()
        r.out = null
        if (++r.restarts >= MAX_RESTARTS) { say(FileMsg.Stop(r.file.id, FileProblem.CHANGING)); return leave(r, FileProblem.CHANGING, Settled(r.file.updatedAt)) }
        inbox.discard(r.file)
        say(FileMsg.Want(r.file.id, 0))
    }

    private suspend fun leave(r: Receiving, problem: String, until: Settled) {
        settled[r.file.id] = until
        // What arrived stays for when there's room again; of a file that's gone or changed, it's no use.
        if (problem == FileProblem.MISSING || problem == FileProblem.CHANGING) drop(r) else { pause(r); current = null }
        mark(r.file.id, problem)
        askNext()
    }

    /** Stops [r] and tells the other side. */
    private suspend fun abandon(r: Receiving) {
        say(FileMsg.Stop(r.file.id))
        drop(r)
    }

    private suspend fun drop(r: Receiving) {
        runCatching { r.out?.close() }
        r.out = null
        runCatching { inbox.discard(r.file) }
        db.files().deleteTransfers(listOf(r.file.id))
        forgetProgress(r.file.id)
        current = null
    }

    /** Keeps the part for the next line. */
    private suspend fun pause(r: Receiving) {
        runCatching { r.out?.close() }
        r.out = null
        db.files().transfer(r.file.id, peerId)?.let { db.files().upsertTransfer(it.copy(bytesDone = r.done)) }
        forgetProgress(r.file.id)
    }

    private fun settle(f: SentFile) { settled[f.id] = Settled(f.updatedAt) }

    private suspend fun mark(id: String, problem: String?) {
        val row = db.files().transfer(id, peerId) ?: FileTransferEntity(id, peerId)
        if (row.problem != problem) db.files().upsertTransfer(row.copy(problem = problem))
    }

    // ---- Sending ----------------------------------------------------------------------------------

    /** The card, when it's a file this device sent to the one on this line. */
    private suspend fun mine(id: String): SentFile? = repos.files.get(id)?.takeIf { it.fromDevice == repos.sync.deviceId() && it.toDevice == peerId }

    private suspend fun serveAll() {
        for (want in wants) {
            serving = want.id
            try { serve(want) } finally { serving = null; forgetProgress(want.id); toServe.decrementAndGet() }
            closeIfDone()
        }
    }

    private suspend fun serve(want: FileMsg.Want) {
        val id = want.id
        val file = mine(id) ?: return send(FileMsg.Gone(id).frame())
        if (file.state != SentFile.OPEN || file.deletedAt != null) return send(FileMsg.Stop(id).frame())
        val place = db.files().place(id)
        val stat = place?.let { access.stat(it.location) } ?: return gone(id)
        mark(id, null)
        // With no size to compare, there's no telling whether it's still the same file.
        val same = stat.size != null && want.size == stat.size && want.modifiedAt == stat.modifiedAt && want.from <= stat.size
        var at = if (same) want.from else 0L
        val input = try { access.open(place.location, at) } catch (_: IOException) { return gone(id) } catch (_: SecurityException) { return gone(id) }
        input.use {
            send(FileMsg.Start(id, at, stat.size, stat.modifiedAt).frame())
            val meter = Meter(id, stat.size, at)
            while (true) {
                val piece = try { nextPiece(input) } catch (_: IOException) { return gone(id) } catch (_: SecurityException) { return gone(id) } ?: break
                if (id in stopped) return send(FileMsg.Stop(id).frame())
                send(piece)
                at += piece.size - 1
                meter.moved(at)
            }
        }
        val after = access.stat(place.location) ?: return gone(id)
        val changed = after.size != stat.size || after.modifiedAt != stat.modifiedAt
        // Not the size it says it is: cut short this once, or an app that says it wrong. The same twice over is the file.
        val odd = !changed && stat.size != null && at != stat.size && oddSizes.put(id, at) != at
        send((if (changed || odd) FileMsg.Changed(id) else FileMsg.End(id, at)).frame())
    }

    private suspend fun gone(id: String) {
        mark(id, FileProblem.MISSING)
        send(FileMsg.Gone(id).frame())
    }

    /** The next piece as a frame, or null at the end. Fills it: some apps hand out a few KB at a time. */
    private fun nextPiece(input: InputStream): ByteArray? {
        val frame = ByteArray(1 + PIECE_BYTES)
        frame[0] = FRAME_PIECE
        var n = 1
        while (n < frame.size) {
            val got = input.read(frame, n, frame.size - n)
            if (got < 0) break
            n += got
        }
        return if (n == 1) null else if (n == frame.size) frame else frame.copyOf(n)
    }

    /** The other device has it. Its card says so too, but this side needn't wait for a sync to know. */
    private suspend fun arrivedThere(id: String) = db.transaction {
        val file = mine(id) ?: return@transaction
        db.files().deleteTransfers(listOf(id))
        if (file.state == SentFile.OPEN) repos.files.upsert(file.copy(state = SentFile.DELIVERED))
    }

    // ---- Progress -----------------------------------------------------------------------------------

    private fun forgetProgress(id: String) = _progress.update { it - id }

    /** Publishes how far a file has got, a few times a second. */
    private inner class Meter(private val id: String, private val total: Long?, private val from: Long) {
        private var shownAt = 0L
        private var markAt = System.nanoTime()
        private var markDone = from
        private var rate: Long? = null

        init { show(from) }

        fun moved(done: Long) {
            val now = System.nanoTime()
            val since = now - markAt
            if (since >= RATE_EVERY_NS) {
                val latest = ((done - markDone) * 1_000_000_000.0 / since).toLong()
                // Smoothed, so the time left doesn't jump about.
                rate = rate?.let { (it * 6 + latest * 4) / 10 } ?: latest
                markAt = now
                markDone = done
            }
            if (now - shownAt >= SHOW_EVERY_NS || done == total) show(done)
        }

        private fun show(done: Long) {
            shownAt = System.nanoTime()
            _progress.update { it + (id to FileProgress(id, done, total, rate)) }
        }
    }

    private companion object {
        const val MAX_RESTARTS = 3
        /** Less free than this counts as full, when a file's size isn't known. */
        const val ROOM_NEEDED = 64L * 1024 * 1024
        const val RATE_EVERY_NS = 1_000_000_000L
        const val SHOW_EVERY_NS = 100_000_000L
    }
}
