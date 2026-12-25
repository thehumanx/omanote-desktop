package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.data.repo.Repositories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import java.util.Base64
import kotlin.math.abs

sealed interface SyncResult {
    data class Done(val received: Int, val sent: Int) : SyncResult
    data object ClockSkew : SyncResult
    data object Incompatible : SyncResult
    /** The connection closed before both sides were done. */
    data object Interrupted : SyncResult
    /** Apart longer than tombstones last: the owner picks which device's copy wins ([Recopy]). */
    data object NeedsChoice : SyncResult
}

/** After a long time apart (spec §4): whose copy wins every difference this once. */
enum class Recopy { KEEP_THIS, KEEP_PEER }

/** Longer apart than erased records are remembered: a merge could bring deleted things back. */
const val RECOPY_AFTER_MS = 180L * 86_400_000L

/** Clocks further apart than this stop a sync: newer-wins can't be trusted (spec §3). */
const val MAX_CLOCK_SKEW_MS = 10 * 60_000L

/**
 * One sync with a paired device over [FrameChannel] (spec §8). Both sides run the same code: each
 * says hello, asks for the other's changes since the last it applied, applies them batch by batch
 * (acking each), fetches pictures its pages need, and says done. With `live`, it stays connected
 * and a [nudge] after a local write brings the other side to ask again.
 */
class SyncSession(
    private val store: SyncStore,
    private val repos: Repositories,
    private val db: OmanoteDb,
    private val images: ImageStore,
    private val clock: () -> Long,
    /** While live: how often to ping, and how long a silent line is given before the session ends. */
    private val pingMs: Long = 15_000,
    private val idleMs: Long = 45_000,
    /** What this app can do beyond version 1, said in the hello ([FEATURE_FILES]). */
    private val features: List<String> = emptyList(),
    /** What the other device can do, once it has said hello. */
    private val onPeerFeatures: (List<String>) -> Unit = {},
    /** The other device has files to move and wants the file line opened. */
    private val onOpenFiles: () -> Unit = {},
) {
    @Volatile private var peerFeatures: List<String> = emptyList()

    private val sendLock = Mutex()
    @Volatile private var active: FrameChannel? = null

    private suspend fun FrameChannel.say(msg: Msg) = sendLock.withLock { send(msg.encode()) }

    /** After a local write: the connected peer asks for changes again. Does nothing when not connected. */
    suspend fun nudge() { active?.let { runCatching { it.say(Msg.Nudge) } } }

    /** Asks the other device to dial the file line. Nothing is sent to one that doesn't know files. */
    suspend fun askToOpenFiles() {
        if (FEATURE_FILES in peerFeatures) active?.let { runCatching { it.say(Msg.OpenFiles) } }
    }

    /** [onRoundComplete]: both sides have everything the other had (each time, while live). */
    suspend fun run(
        channel: FrameChannel,
        peerId: String,
        live: Boolean = false,
        protocol: Int = PROTOCOL_VERSION,
        recopy: Recopy? = null,
        onRoundComplete: () -> Unit = {},
    ): SyncResult {
        active = channel
        try {
            return exchange(channel, peerId, live, protocol, recopy, onRoundComplete)
        } finally {
            if (active === channel) active = null
        }
    }

    private suspend fun exchange(channel: FrameChannel, peerId: String, live: Boolean, protocol: Int, recopy: Recopy?, onRoundComplete: () -> Unit): SyncResult = coroutineScope {
        // Reading runs on its own, always draining the line, so neither side can stall the other by
        // writing while the other writes too (TCP buffers fill after a few hundred KB).
        val inbox = Channel<ByteArray?>(Channel.UNLIMITED)
        val reader = launch(Dispatchers.IO) {
            try {
                while (true) {
                    val frame = channel.receive()
                    inbox.send(frame)
                    if (frame == null) break
                }
            } catch (e: Exception) {
                inbox.send(null)
            }
        }
        // A ping keeps a quiet line alive; a line silent for longer than idleMs has dropped.
        val pinger = launch {
            while (true) {
                delay(pingMs)
                runCatching { channel.say(Msg.Ping) }
            }
        }
        try {
            converse(channel, peerId, live, protocol, recopy, onRoundComplete) { withTimeoutOrNull(idleMs) { inbox.receive() } }
        } catch (e: Exception) {
            // The other side hung up while this one was still writing: the line dropped. (A real
            // cancellation of this coroutine is passed on.)
            ensureActive()
            SyncResult.Interrupted
        } finally {
            pinger.cancel()
            // Closing unblocks a read in progress, so the reader ends too.
            channel.close()
            reader.cancel()
        }
    }

    private suspend fun converse(
        channel: FrameChannel,
        peerId: String,
        live: Boolean,
        protocol: Int,
        recopy: Recopy?,
        onRoundComplete: () -> Unit,
        next: suspend () -> ByteArray?,
    ): SyncResult {
        /** The next message that isn't a ping, or null once the line has closed or gone quiet. */
        suspend fun receive(): Msg? {
            while (true) {
                val msg = next()?.let(::decodeMsg) ?: return null
                if (msg != Msg.Ping) return msg
            }
        }
        val self = repos.sync.deviceId()
        val myKeeper = when (recopy) { Recopy.KEEP_THIS -> self; Recopy.KEEP_PEER -> peerId; null -> null }
        channel.say(Msg.Hello(self, protocol, clock(), myKeeper, features))
        val hello = receive() as? Msg.Hello ?: return SyncResult.Interrupted
        if (hello.protocol != protocol) { runCatching { channel.say(Msg.Bye("protocol")) }; return SyncResult.Incompatible }
        if (hello.deviceId != peerId) { runCatching { channel.say(Msg.Bye("device")) }; return SyncResult.Incompatible }
        if (abs(hello.clockMillis - clock()) > MAX_CLOCK_SKEW_MS) { runCatching { channel.say(Msg.Bye("clock")) }; return SyncResult.ClockSkew }
        peerFeatures = hello.features
        onPeerFeatures(hello.features)
        val peerName = db.sync().peer(peerId)?.name ?: "Another device"
        // Both devices chose, differently (each kept its own, or each the other's): ask again.
        if (myKeeper != null && hello.recopyKeeper != null && myKeeper != hello.recopyKeeper) {
            runCatching { channel.say(Msg.Bye("choice")) }
            return SyncResult.NeedsChoice
        }
        val keeper = myKeeper ?: hello.recopyKeeper
        val lastSynced = db.sync().peer(peerId)?.lastSyncedAt
        if (keeper == null && lastSynced != null && clock() - lastSynced > RECOPY_AFTER_MS) {
            runCatching { channel.say(Msg.Bye("choice")) }
            return SyncResult.NeedsChoice
        }
        // The keeper's copy wins everything this once: the other side pulls it all and takes it as
        // is. Only for that first pull; later rounds on a live line merge as usual.
        var forced = keeper == peerId

        var received = 0
        var sent = 0
        var pullDone = false
        var peerDone = false
        var firstAsk = true
        suspend fun askForChanges() {
            val since = if (forced && firstAsk) 0L else db.sync().peer(peerId)?.lastSeqFromPeer ?: 0L
            firstAsk = false
            channel.say(Msg.Changes(since))
        }
        /** Both sides have everything: only now does it count as synced (a drop before this re-asks). */
        suspend fun roundComplete() {
            db.sync().peer(peerId)?.let { db.sync().upsertPeer(it.copy(lastSyncedAt = clock())) }
            onRoundComplete()
        }
        suspend fun finishPull() {
            pullDone = true
            forced = false
            channel.say(Msg.Done)
            if (peerDone) roundComplete()
        }
        // The keeper only sends this round, so its copy is what both end up with; the next sync
        // brings over anything that was only on the other device.
        if (keeper == self) finishPull() else askForChanges()
        while (true) {
            if (!live && pullDone && peerDone) return SyncResult.Done(received, sent)
            val msg = receive() ?: return if (pullDone && peerDone && !live) SyncResult.Done(received, sent) else SyncResult.Interrupted
            when (msg) {
                is Msg.Changes -> {
                    var since = msg.sinceSeq
                    do {
                        val batch = store.changesSince(since)
                        channel.say(Msg.Batch(batch))
                        sent += batch.rows.size
                        since = batch.upToSeq
                    } while (batch.more)
                }
                is Msg.Batch -> {
                    received += store.apply(msg.batch, peerId, peerName, force = forced).written
                    db.sync().peer(peerId)?.let { db.sync().upsertPeer(it.copy(lastSeqFromPeer = msg.batch.upToSeq)) }
                    channel.say(Msg.Ack(msg.batch.upToSeq))
                    if (!msg.batch.more) {
                        val missing = store.missingImageKeys()
                        if (missing.isEmpty()) finishPull() else channel.say(Msg.NeedImages(missing))
                    }
                }
                is Msg.Ack -> db.sync().peer(peerId)?.let { if (msg.upToSeq > it.lastSeqAckedByPeer) db.sync().upsertPeer(it.copy(lastSeqAckedByPeer = msg.upToSeq)) }
                is Msg.NeedImages -> {
                    for (key in msg.keys) {
                        val file = images.fileFor(key) ?: continue
                        val mime = db.images().get(key)?.mimeType ?: "application/octet-stream"
                        channel.say(Msg.Image(key, mime, Base64.getEncoder().encodeToString(file.readBytes())))
                    }
                    channel.say(Msg.ImagesDone)
                }
                is Msg.Image -> images.put(msg.key, Base64.getDecoder().decode(msg.base64), msg.mime)
                Msg.ImagesDone -> finishPull()
                Msg.Done -> { peerDone = true; if (pullDone) roundComplete() }
                Msg.Nudge -> askForChanges()
                Msg.OpenFiles -> onOpenFiles()
                Msg.Ping -> Unit
                is Msg.Bye -> return when (msg.reason) {
                    "clock" -> SyncResult.ClockSkew
                    "choice" -> SyncResult.NeedsChoice
                    "protocol", "device" -> SyncResult.Incompatible
                    else -> if (pullDone && peerDone) SyncResult.Done(received, sent) else SyncResult.Interrupted
                }
                is Msg.Hello -> return SyncResult.Incompatible
            }
        }
    }
}
