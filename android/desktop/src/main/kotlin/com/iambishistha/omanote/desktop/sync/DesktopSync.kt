package com.iambishistha.omanote.desktop.sync

import com.iambishistha.omanote.data.sync.Discovery
import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.data.sync.Recopy
import com.iambishistha.omanote.data.sync.SyncCoordinator
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.data.sync.SyncStore
import com.iambishistha.omanote.data.sync.TlsChannel
import com.iambishistha.omanote.data.sync.checkSyncIdentity
import com.iambishistha.omanote.AppContainer
import com.iambishistha.omanote.system.sync.SyncHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress

/**
 * The desktop's fixed ports, so a firewall (ufw on the owner's laptop) can let the phone in once:
 * sync on [SYNC_PORT], pairing on [PAIR_PORT]. Either falls back to any free port when taken.
 */
const val SYNC_PORT = 47231
const val PAIR_PORT = 47232

/** [block] on [port], or on any free port when that one is taken (a second copy of the app). */
private suspend fun <T> onPort(port: Int, block: suspend (Int) -> T): T = try { block(port) } catch (e: java.net.BindException) { block(0) }

/**
 * Direct sync on the desktop (spec "Sync runs"): the same coordinator as the phone, while the window
 * is open ([start] on launch, [stop] on close), and only once a device is paired.
 */
class DesktopSync(
    private val container: AppContainer,
    /** The data folder: the sync key lives beside the database. */
    private val dir: File,
    private val discovery: () -> Discovery = { JmdnsDiscovery() },
) : SyncHost {
    private val db = container.db
    private val repos = container.repos
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = SyncStore(db, repos) { }
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    override val status: StateFlow<SyncStatus> = _status
    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    override val connected: StateFlow<Set<String>> = _connected
    override val peers = db.sync().observePeers()

    @Volatile private var coordinator: SyncCoordinator? = null
    @Volatile private var running: Job? = null
    private val keyLock = Mutex()
    @Volatile private var key: DesktopIdentity? = null

    /**
     * This computer's sync key. A database copied from another install takes a new device id and
     * forgets its pairings here ([checkSyncIdentity]), as on the phone.
     */
    suspend fun identity(): DesktopIdentity = keyLock.withLock {
        key ?: withContext(Dispatchers.IO) {
            val identity = DesktopIdentity.loadOrCreate(File(dir, "sync-key.p12"), repos.sync.deviceId())
            checkSyncIdentity(db, repos, identity.certSha256)
            identity
        }.also { key = it }
    }

    /** The name other devices see, from the computer's name, set once. */
    private suspend fun ensureName() {
        if (db.sync().meta("deviceName") != null) return
        val host = runCatching { InetAddress.getLocalHost().hostName }.getOrNull()?.takeIf { it.isNotBlank() && it != "localhost" }
        repos.sync.setDeviceName(host ?: "Linux computer")
    }

    /** This computer's name as other devices see it. */
    suspend fun deviceName(): String { ensureName(); return repos.sync.deviceName() }

    override suspend fun pairing(): Pairing { ensureName(); return Pairing(db, repos, identity(), container.clock::now) }

    override fun localAddress(): String? = localNetworkAddress()

    override val pairPort: Int get() = PAIR_PORT

    /** Shows a pairing code on [host] (this computer's address on the Wi-Fi). */
    suspend fun offer(host: String): Pairing.Open {
        ensureName()
        val pairing = Pairing(db, repos, identity(), container.clock::now)
        return onPort(PAIR_PORT) { pairing.offer(host, it) }
    }

    override fun start() {
        if (running?.isActive == true) return
        running = scope.launch {
            try {
                startNow()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _status.value = SyncStatus.Unavailable(e.message ?: "Sync couldn't start")
            }
        }
    }

    private suspend fun startNow() = coroutineScope {
        ensureName()
        val identity = identity()
        if (db.sync().peers().isEmpty()) return@coroutineScope
        val paired = db.sync().observePeers().stateIn(this)
        val c = SyncCoordinator(
            repos, db, store, container.images,
            discovery = discovery(),
            listen = { onPort(SYNC_PORT) { port -> TlsChannel.listen(identity, trusted = { paired.value.map { it.certSha256 }.toSet() }, port = port) } },
            connect = { found, peer -> TlsChannel.connect(identity, found.host, found.port, peer.certSha256) },
            clock = container.clock::now,
        )
        coordinator = c
        c.start(this)
        launch { c.status.collect { _status.value = it } }
        launch { c.connected.collect { _connected.value = it } }
    }

    override fun stop() {
        coordinator?.stop()
        coordinator = null
        running?.cancel()
        running = null
        _connected.value = emptySet()
        if (_status.value == SyncStatus.Syncing) _status.value = SyncStatus.Idle
    }

    /** After a new pairing or an unpairing: reconnect with the current list of devices. */
    override fun restart() { stop(); start() }

    /** After a long time apart: whose copy wins on the next connection with [peerId]. */
    override fun choose(peerId: String, recopy: Recopy) {
        coordinator?.choose(peerId, recopy)
        _status.value = SyncStatus.Idle
        coordinator?.let { c -> c.stop(); c.start(scope) }
    }

    override fun unpair(peerId: String) {
        scope.launch {
            db.sync().deletePeer(peerId)
            restart()
        }
    }

    /** Closing the window: stops syncing and every job, so nothing is left running. */
    fun close() {
        stop()
        scope.cancel()
    }

    /** As [close], then waits for the sync's work to end (before the database closes). */
    suspend fun closeAndWait() {
        stop()
        scope.coroutineContext[Job]!!.cancelAndJoin()
    }
}
