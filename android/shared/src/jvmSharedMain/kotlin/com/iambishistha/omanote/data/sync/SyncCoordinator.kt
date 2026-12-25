package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.transfer.FileLink
import com.iambishistha.omanote.data.transfer.FileTransfers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** A paired device seen on the network: where to reach it. */
data class Found(val deviceId: String, val host: String, val port: Int)

/** Advertising this device on the local network and seeing others (Android's NSD; JmDNS on desktop). */
interface Discovery {
    fun advertise(deviceId: String, port: Int)
    fun found(): Flow<Found>
    fun stop()
}

/** Where incoming connections arrive: the TLS server, or a fake in tests. */
interface SyncListener {
    val port: Int
    suspend fun accept(): Incoming
    fun close()
}

/** A connection that has arrived; [open] finishes its handshake: the channel and the other device's certificate SHA-256. */
fun interface Incoming {
    suspend fun open(): Pair<FrameChannel, String>
}

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class Synced(val at: Long) : SyncStatus
    data object ClockSkew : SyncStatus
    data class NeedsChoice(val peerId: String) : SyncStatus
    /** Sync couldn't start on this device (the network service or the port failed). */
    data class Unavailable(val reason: String) : SyncStatus
}

/**
 * Runs sync while the app is open (spec §6, §9): listens for paired devices, advertises this one,
 * dials a paired device it sees when its own id is the lower one (so the two don't both dial),
 * keeps each connection live, and nudges the other side after every local write.
 */
class SyncCoordinator(
    private val repos: Repositories,
    private val db: OmanoteDb,
    private val store: SyncStore,
    private val images: ImageStore,
    private val discovery: Discovery,
    private val listen: suspend () -> SyncListener,
    private val connect: suspend (Found, PeerEntity) -> FrameChannel,
    private val clock: () -> Long,
    /** Sending files (spec 2026-12-24-file-sending); null on a platform that can't yet, which then doesn't claim it. */
    private val files: FileTransfers? = null,
    /** A paired device opened a file line (its first frame, a [LineHello], still to read). Owns the channel until it returns. */
    private val onFileLine: suspend (FrameChannel, PeerEntity) -> Unit = { channel, peer -> files?.accept(channel, peer.deviceId) },
    /** A paired device sent a page to open here; null where nothing opens them, and then it isn't claimed. */
    private val onOpenLink: ((PeerEntity, String) -> Unit)? = null,
    /** How long a new line has to say what it's for. */
    private val firstFrameTimeoutMs: Long = 10_000,
) {
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status

    private val sessions = ConcurrentHashMap<String, SyncSession>()
    /** Each connected device's line, so leaving the app or a newer connection can close it. */
    private val lines = ConcurrentHashMap<String, FrameChannel>()
    /** Where each paired device was last seen on the network, for dialling again after a drop. */
    private val seen = ConcurrentHashMap<String, Found>()
    /** Devices with a dial loop running, so a repeated sighting doesn't start a second one. */
    private val dialing = ConcurrentHashMap.newKeySet<String>()
    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    /** The paired devices connected right now (on this Wi-Fi, app open). */
    val connected: StateFlow<Set<String>> = _connected

    private val _takesLinks = MutableStateFlow<Set<String>>(emptySet())
    /** The [connected] devices whose app opens links sent to it. */
    val takesLinks: StateFlow<Set<String>> = _takesLinks

    /** Opens [url] on [peerId], if it's connected and knows how. */
    suspend fun openLink(peerId: String, url: String): Boolean = sessions[peerId]?.openLink(url) ?: false

    /** After [SyncStatus.NeedsChoice]: whose copy wins when [peerId] next connects, however long that takes. */
    suspend fun choose(peerId: String, recopy: Recopy) {
        db.sync().setMeta(SyncMetaEntity(choiceKey(peerId), "${recopy.name}|${clock()}"))
        if ((_status.value as? SyncStatus.NeedsChoice)?.peerId == peerId) _status.value = SyncStatus.Idle
    }

    private fun choiceKey(peerId: String) = "recopy:$peerId"

    /** Tells [peerId], if it's connected, that it's no longer paired. Call before forgetting it. */
    suspend fun sayUnpaired(peerId: String) { sessions[peerId]?.sayUnpaired() }

    @Volatile private var job: Job? = null
    @Volatile private var listener: SyncListener? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch {
            // A failure starting (the port, the network service) is reported, never thrown out to
            // the app: a paired user's every launch would otherwise crash.
            val self: String
            val l: SyncListener
            try {
                self = repos.sync.deviceId()
                l = listen().also { listener = it }
                discovery.advertise(self, l.port)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _status.value = SyncStatus.Unavailable(e.message ?: "Sync couldn't start")
                return@launch
            }
            launch {
                while (isActive) {
                    val incoming = runCatching { l.accept() }.getOrNull()
                    if (incoming == null) {
                        // The listener failed or was closed: a closed one ends the loop.
                        if (!isActive || listener !== l) break
                        delay(100)
                        continue
                    }
                    // The handshake runs apart from the loop, so a silent device can't hold up the next.
                    launch {
                        val (channel, sha) = runCatching { incoming.open() }.getOrNull() ?: return@launch
                        val peer = db.sync().peers().firstOrNull { it.certSha256 == sha }
                        if (peer == null) channel.close() else welcome(channel, peer)
                    }
                }
            }
            launch {
                discovery.found().catch { _status.value = SyncStatus.Unavailable(it.message ?: "Couldn't look for devices") }.collect { found ->
                    if (found.deviceId == self || self >= found.deviceId) return@collect
                    seen[found.deviceId] = found
                    // Discovery reports a device more than once: dial only when not connected and not
                    // already dialling. A line left open by a device that went away ends on its own
                    // (closed by its stop(), or by the idle timeout), and the dial loop takes over.
                    if (!sessions.containsKey(found.deviceId) && dialing.add(found.deviceId)) {
                        launch { try { dial(found.deviceId, self) } finally { dialing.remove(found.deviceId) } }
                    }
                }
            }
            launch {
                // After a local write (debounced), the connected devices ask for it.
                db.sync().observeSeq().drop(1).collectLatest {
                    delay(300)
                    sessions.values.forEach { it.nudge() }
                }
            }
        }
    }

    /**
     * A paired device's new line: its first frame says what it's for. Read before [runSession],
     * which closes the older sync line to that device: a file line mustn't.
     */
    private suspend fun welcome(channel: FrameChannel, peer: PeerEntity) {
        // Closing the line is what ends a blocked read, so the limit closes it rather than cancelling.
        val first = coroutineScope {
            var heard = false
            // In finally, so leaving the app (which cancels this) ends the read too.
            val limit = launch { try { delay(firstFrameTimeoutMs) } finally { if (!heard) channel.close() } }
            runCatching { channel.receive() }.getOrNull().also { heard = true; limit.cancel() }
        }
        if (first == null) return channel.close()
        val line = PrefixedChannel(first, channel)
        when (lineKind(first)) {
            LineKind.SYNC -> runSession(line, peer)
            LineKind.FILES -> try { onFileLine(line, peer) } finally { line.close() }
        }
    }

    /**
     * Dials [peerId] where it was last seen, and dials again after a dropped line (backing off from
     * 1 s to 30 s) for as long as sync runs and the device is paired. Only the lower id dials.
     */
    private suspend fun dial(peerId: String, self: String) {
        if (self >= peerId) return
        var wait = 1_000L
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            val peer = db.sync().peer(peerId) ?: return
            val found = seen[peerId] ?: return
            val channel = runCatching { connect(found, peer) }.getOrNull()
            if (channel != null) {
                when (runSession(channel, peer, redial = { connect(seen[peerId] ?: found, peer) })) {
                    SyncResult.ClockSkew, SyncResult.Incompatible, SyncResult.NeedsChoice -> return
                    else -> wait = 1_000L
                }
            }
            delay(wait)
            wait = minOf(wait * 2, 30_000L)
        }
    }

    /** [redial]: how this side opens another line to the device; null when the device dialled us. */
    private suspend fun runSession(channel: FrameChannel, peer: PeerEntity, redial: (suspend () -> FrameChannel)? = null): SyncResult? = coroutineScope {
        val features = CompletableDeferred<List<String>>()
        val session = SyncSession(
            store, repos, db, images, clock,
            features = listOfNotNull(FEATURE_FILES.takeIf { files != null }, FEATURE_LINKS.takeIf { onOpenLink != null }),
            onPeerFeatures = { can ->
                _takesLinks.update { if (FEATURE_LINKS in can) it + peer.deviceId else it - peer.deviceId }
                features.complete(can)
            },
            onOpenFiles = { files?.requested(peer.deviceId) },
            onOpenLink = { onOpenLink?.invoke(peer, it) },
        )
        val transfers = files?.let {
            launch {
                val can = features.await()
                it.met(peer.deviceId, can)
                if (FEATURE_FILES in can) it.attend(peer.deviceId, object : FileLink {
                    override val dials = redial != null
                    override suspend fun dial() = redial?.invoke()
                    override suspend fun ask() = session.askToOpenFiles()
                })
            }
        }
        // A newer connection replaces an older one to the same device (its line is likely stale).
        sessions.put(peer.deviceId, session)
        lines.put(peer.deviceId, channel)?.close()
        _connected.value = sessions.keys.toSet()
        _status.value = SyncStatus.Syncing
        try {
            val choice = db.sync().meta(choiceKey(peer.deviceId))
            val recopy = Recopy.entries.firstOrNull { it.name == choice?.substringBefore('|') }
            val chosenAt = choice?.substringAfter('|', "")?.toLongOrNull() ?: Long.MAX_VALUE
            val result = session.run(channel, peer.deviceId, live = true, recopy = recopy, chosenAt = chosenAt, onRoundComplete = {
                _status.value = SyncStatus.Synced(clock())
                // Used now, and kept until here so a dropped line doesn't lose it.
                if (recopy != null) launch { db.sync().deleteMeta(choiceKey(peer.deviceId)) }
                files?.look(peer.deviceId)
            })
            when (result) {
                SyncResult.ClockSkew -> _status.value = SyncStatus.ClockSkew
                SyncResult.NeedsChoice -> {
                    db.sync().deleteMeta(choiceKey(peer.deviceId))
                    _status.value = SyncStatus.NeedsChoice(peer.deviceId)
                }
                else -> if (_status.value == SyncStatus.Syncing) _status.value = SyncStatus.Idle
            }
            result
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (_status.value == SyncStatus.Syncing) _status.value = SyncStatus.Idle
            null
        } finally {
            transfers?.cancel()
            // Not when a newer connection has taken this one's place.
            if (sessions.remove(peer.deviceId, session)) _takesLinks.update { it - peer.deviceId }
            lines.remove(peer.deviceId, channel)
            _connected.value = sessions.keys.toSet()
            channel.close()
        }
    }

    /** Leaving the app: stop listening, advertising and every connection. */
    fun stop() {
        job?.cancel()
        job = null
        listener?.close()
        listener = null
        discovery.stop()
        // Close every line: a read blocked on a socket doesn't end with the coroutine.
        lines.values.forEach { it.close() }
        lines.clear()
        sessions.clear()
        seen.clear()
        dialing.clear()
        _connected.value = emptySet()
        _takesLinks.value = emptySet()
        if (_status.value == SyncStatus.Syncing) _status.value = SyncStatus.Idle
    }
}
