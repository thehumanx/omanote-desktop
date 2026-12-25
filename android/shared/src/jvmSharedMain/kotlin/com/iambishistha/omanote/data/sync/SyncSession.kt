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
import java.util.concurrent.atomic.AtomicLong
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

/** Received and not yet applied, at most: past it the line ends, and the next one carries on from what was applied. */
private const val MAX_WAITING_BYTES = 64L * 1024 * 1024

/** Counted for each frame on top of its size, so a flood of tiny ones is limited too. */
private const val FRAME_OVERHEAD = 100

/** How many pictures are asked for at once, so they don't all wait in memory together. */
private const val PICTURES_AT_ONCE = 20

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
    /** The other device sent a page to open here. */
    private val onOpenLink: (String) -> Unit = {},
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

    /** Sends a page to open there; false when it couldn't be, or that device's app doesn't know how. */
    suspend fun openLink(url: String): Boolean {
        if (FEATURE_LINKS !in peerFeatures || !isSendableLink(url)) return false
        return active?.let { runCatching { it.say(Msg.OpenLink(url)) }.isSuccess } ?: false
    }

    /** This device unpaired the other one: say so, if it's connected. An older app only ends the line. */
    suspend fun sayUnpaired() { active?.let { runCatching { it.say(Msg.Bye(BYE_UNPAIRED)) } } }

    /** [onRoundComplete]: both sides have everything the other had (each time, while live). */
    suspend fun run(
        channel: FrameChannel,
        peerId: String,
        live: Boolean = false,
        protocol: Int = PROTOCOL_VERSION,
        recopy: Recopy? = null,
        /** When [recopy] was chosen: what was edited here since then merges as usual. */
        chosenAt: Long = Long.MAX_VALUE,
        onRoundComplete: () -> Unit = {},
    ): SyncResult {
        active = channel
        try {
            return exchange(channel, peerId, live, protocol, recopy, chosenAt, onRoundComplete)
        } finally {
            if (active === channel) active = null
        }
    }

    private suspend fun exchange(channel: FrameChannel, peerId: String, live: Boolean, protocol: Int, recopy: Recopy?, chosenAt: Long, onRoundComplete: () -> Unit): SyncResult = coroutineScope {
        // Reading runs on its own, always draining the line, so neither side can stall the other by
        // writing while the other writes too (TCP buffers fill after a few hundred KB).
        val inbox = Channel<ByteArray?>(Channel.UNLIMITED)
        val waiting = AtomicLong()
        val reader = launch(Dispatchers.IO) {
            try {
                while (true) {
                    val frame = channel.receive()
                    val full = frame != null && waiting.addAndGet(frame.size.toLong() + FRAME_OVERHEAD) > MAX_WAITING_BYTES
                    inbox.send(frame)
                    if (full) inbox.send(null)
                    if (frame == null || full) break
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
            converse(channel, peerId, live, protocol, recopy, chosenAt, onRoundComplete) {
                withTimeoutOrNull(idleMs) { inbox.receive() }?.also { waiting.addAndGet(-(it.size.toLong() + FRAME_OVERHEAD)) }
            }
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
        chosenAt: Long,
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
        channel.say(Msg.Hello(self, protocol, clock(), myKeeper, features, chosenAt.takeIf { myKeeper != null && it != Long.MAX_VALUE }))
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
        // Chosen here, or there: then its time is by the peer's clock.
        val forceUntil = if (myKeeper != null) chosenAt else hello.recopyChosenAt?.let { it - hello.clockMillis + clock() } ?: Long.MAX_VALUE

        var received = 0
        var sent = 0
        var pullDone = false
        var peerDone = false
        var firstAsk = true
        var pictures = emptyList<String>()
        suspend fun askForChanges() {
            val since = if (forced && firstAsk) 0L else db.sync().peer(peerId)?.lastSeqFromPeer ?: 0L
            firstAsk = false
            channel.say(Msg.Changes(since))
        }
        /** Both sides have everything: only now does it count as synced (a drop before this re-asks). */
        suspend fun roundComplete() {
            db.sync().setSyncedAt(peerId, clock())
            onRoundComplete()
        }
        suspend fun finishPull() {
            pullDone = true
            forced = false
            channel.say(Msg.Done)
            if (peerDone) roundComplete()
        }
        suspend fun askForPictures() {
            if (pictures.isEmpty()) return finishPull()
            channel.say(Msg.NeedImages(pictures.take(PICTURES_AT_ONCE)))
            pictures = pictures.drop(PICTURES_AT_ONCE)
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
                    // It has more of our changes than we ever sent it: this database was put back from an older copy.
                    // (One from before that was kept shows it only while it has made fewer than the peer has.)
                    val sentBefore = repos.sync.sentTo(peerId)
                    if (sentBefore != null && since > sentBefore) repos.sync.putBack(sentBefore, since)
                    else if (since > repos.sync.currentSeq()) repos.sync.startOver(since)
                    do {
                        val batch = store.changesSince(since)
                        repos.sync.noteSent(peerId, batch.upToSeq)
                        channel.say(Msg.Batch(batch))
                        sent += batch.rows.size
                        since = batch.upToSeq
                    } while (batch.more)
                }
                is Msg.Batch -> {
                    received += store.apply(msg.batch, peerId, peerName, force = forced, forceUntil = forceUntil).written
                    db.sync().setSeqFromPeer(peerId, msg.batch.upToSeq)
                    channel.say(Msg.Ack(msg.batch.upToSeq))
                    if (!msg.batch.more) {
                        pictures = store.missingImageKeys()
                        askForPictures()
                    }
                }
                is Msg.Ack -> db.sync().setSeqAckedByPeer(peerId, msg.upToSeq)
                is Msg.NeedImages -> {
                    for (key in msg.keys) {
                        val file = images.fileFor(key) ?: continue
                        val mime = db.images().get(key)?.mimeType ?: "application/octet-stream"
                        channel.say(Msg.Image(key, mime, Base64.getEncoder().encodeToString(file.readBytes())))
                    }
                    channel.say(Msg.ImagesDone)
                }
                is Msg.Image -> images.put(msg.key, Base64.getDecoder().decode(msg.base64), msg.mime)
                Msg.ImagesDone -> askForPictures()
                Msg.Done -> { peerDone = true; if (pullDone) roundComplete() }
                Msg.Nudge -> askForChanges()
                Msg.OpenFiles -> onOpenFiles()
                is Msg.OpenLink -> if (isSendableLink(msg.url)) onOpenLink(msg.url)
                Msg.Ping -> Unit
                is Msg.Bye -> return when (msg.reason) {
                    BYE_UNPAIRED -> {
                        com.iambishistha.omanote.data.transfer.cancelOpenFiles(db, repos, peerId)
                        db.sync().deletePeer(peerId)
                        SyncResult.Incompatible
                    }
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
