package com.iambishistha.omanote.desktop.sync

import com.iambishistha.omanote.data.sync.Discovery
import com.iambishistha.omanote.data.sync.PAIR_PORT
import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.data.sync.Recopy
import com.iambishistha.omanote.data.sync.SyncCoordinator
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.data.sync.SyncStore
import com.iambishistha.omanote.data.sync.TlsChannel
import com.iambishistha.omanote.data.sync.checkSyncIdentity
import com.iambishistha.omanote.data.sync.listenForSync
import com.iambishistha.omanote.data.sync.onPort
import com.iambishistha.omanote.data.sync.sha256Hex
import com.iambishistha.omanote.AppContainer
import com.iambishistha.omanote.system.sync.LinkIn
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress

/**
 * Direct sync on the desktop (spec "Sync runs"): the same coordinator as the phone, while the window
 * is open ([start] on launch, [stop] on close), and only once a device is paired.
 */
class DesktopSync(
    private val container: AppContainer,
    /** The data folder: the sync key lives beside the database. */
    private val dir: File,
    private val discovery: () -> Discovery = { JmdnsDiscovery() },
    override val files: com.iambishistha.omanote.data.transfer.FileTransfers? = null,
    /** Todos a sync changed, for their reminders. */
    onTodosChanged: suspend (Collection<String>) -> Unit = {},
    /** Which computer this is; null when it can't be told. */
    private val machine: () -> String? = ::machineId,
) : SyncHost {
    private val db = container.db
    private val repos = container.repos
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = SyncStore(db, repos, onTodosChanged)
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    override val status: StateFlow<SyncStatus> = _status
    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    override val connected: StateFlow<Set<String>> = _connected
    private val _takesLinks = MutableStateFlow<Set<String>>(emptySet())
    override val takesLinks: StateFlow<Set<String>> = _takesLinks
    private val arrived = kotlinx.coroutines.channels.Channel<LinkIn>(kotlinx.coroutines.channels.Channel.CONFLATED)
    override val linksIn = arrived.receiveAsFlow()
    override suspend fun openLink(peerId: String, url: String): Boolean = coordinator?.openLink(peerId, url) ?: false
    override val peers = db.sync().observePeers()

    @Volatile private var coordinator: SyncCoordinator? = null
    @Volatile private var running: Job? = null
    private val keyLock = Mutex()
    @Volatile private var key: DesktopIdentity? = null

    /** This data folder came from another computer, so its paired devices have to be paired again. */
    @Volatile var onMoved: () -> Unit = {}

    /**
     * This computer's sync key. A database copied from another install takes a new device id and
     * forgets its pairings here ([checkSyncIdentity]), as on the phone. The key is in the data folder,
     * so a copy of the whole folder has it too: on another computer it's thrown away and made again,
     * or two computers would be one device and each would miss the other's changes.
     */
    suspend fun identity(): DesktopIdentity = keyLock.withLock {
        key ?: withContext(Dispatchers.IO) {
            val file = File(dir, "sync-key.p12")
            val here = machine()?.let { sha256Hex(it.toByteArray()) }
            val was = db.sync().meta(KEY_MACHINE)
            if (here != null && was != null && was != here) file.delete()
            val paired = db.sync().peers().isNotEmpty()
            val identity = DesktopIdentity.loadOrCreate(file, repos.sync.deviceId())
            val moved = checkSyncIdentity(db, repos, identity.certSha256)
            if (here != null && was != here) db.sync().setMeta(com.iambishistha.omanote.data.sync.SyncMetaEntity(KEY_MACHINE, here))
            if (moved && paired) onMoved()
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
            listen = { listenForSync(identity, trusted = { paired.value.map { it.certSha256 }.toSet() }) },
            connect = { found, peer -> TlsChannel.connect(identity, found.host, found.port, peer.certSha256) },
            clock = container.clock::now,
            files = files,
            onOpenLink = { peer, url -> arrived.trySend(LinkIn(peer.name, url)) },
        )
        coordinator = c
        c.start(this)
        launch { c.status.collect { _status.value = it } }
        launch { c.connected.collect { _connected.value = it } }
        launch { c.takesLinks.collect { _takesLinks.value = it } }
    }

    override fun stop() {
        coordinator?.stop()
        coordinator = null
        running?.cancel()
        running = null
        _connected.value = emptySet()
        _takesLinks.value = emptySet()
        if (_status.value == SyncStatus.Syncing) _status.value = SyncStatus.Idle
    }

    /** After a new pairing or an unpairing: reconnect with the current list of devices. */
    override fun restart() { stop(); start() }

    /** After a long time apart: whose copy wins on the next connection with [peerId]. */
    override fun choose(peerId: String, recopy: Recopy) {
        val c = coordinator ?: return
        scope.launch {
            c.choose(peerId, recopy)
            _status.value = SyncStatus.Idle
            // Reconnect so the choice is used now.
            c.stop()
            c.start(scope)
        }
    }

    override fun unpair(peerId: String) {
        scope.launch {
            com.iambishistha.omanote.data.transfer.cancelOpenFiles(db, repos, peerId)
            files?.tidy(peerId)
            coordinator?.sayUnpaired(peerId)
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

private const val KEY_MACHINE = "machine"

/** The system's own id for this computer, which stays the same across restarts and new names. */
private fun machineId(): String? = runCatching {
    fun run(vararg command: String) = ProcessBuilder(*command).redirectErrorStream(true).start().inputStream.bufferedReader().readText()
    val os = System.getProperty("os.name").orEmpty()
    when {
        os.startsWith("Windows") -> Regex("MachineGuid\\s+REG_SZ\\s+(\\S+)").find(run("reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid"))?.groupValues?.get(1)
        os.startsWith("Mac") -> Regex("\"IOPlatformUUID\" = \"([^\"]+)\"").find(run("ioreg", "-rd1", "-c", "IOPlatformExpertDevice"))?.groupValues?.get(1)
        else -> File("/etc/machine-id").readText().trim()
    }?.ifEmpty { null }
}.getOrNull()
