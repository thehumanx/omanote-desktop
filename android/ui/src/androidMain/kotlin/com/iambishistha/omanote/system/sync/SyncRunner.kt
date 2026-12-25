package com.iambishistha.omanote.system.sync

import android.content.Context
import android.os.Build
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.data.sync.SyncCoordinator
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.data.sync.SyncStore
import com.iambishistha.omanote.data.sync.TlsChannel
import com.iambishistha.omanote.domain.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Direct sync on Android (spec §9): runs only while the app is in the foreground, and only once a
 * device is paired. The one exception is a file on its way when the app is left: see
 * [com.iambishistha.omanote.system.files.AwaySync], which starts and stops this.
 */
class SyncRunner(
    private val context: Context,
    private val db: OmanoteDb,
    private val repos: Repositories,
    private val images: ImageStore,
    private val clock: Clock,
    private val scope: CoroutineScope,
    onTodosChanged: suspend (Collection<String>) -> Unit,
    override val files: com.iambishistha.omanote.data.transfer.FileTransfers? = null,
) : SyncHost {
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

    /** The paired devices, for Settings → Sync. */
    override val peers = db.sync().observePeers()
    @Volatile private var coordinator: SyncCoordinator? = null
    @Volatile private var running: kotlinx.coroutines.Job? = null

    /**
     * This install's sync key (off the main thread: the Keystore is slow). A database restored from
     * another install takes a new device id and forgets its pairings here ([checkSyncIdentity]).
     */
    private suspend fun identity(): AndroidDeviceIdentity = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val identity = AndroidDeviceIdentity.load(repos.sync.deviceId())
        com.iambishistha.omanote.data.sync.checkSyncIdentity(db, repos, identity.certSha256)
        identity
    }

    /** Pairing uses the same key the sync does. */
    override suspend fun pairing(): Pairing = Pairing(db, repos, identity(), clock::now)

    override fun start() {
        if (running?.isActive == true) return
        running = scope.launch {
            try {
                startNow()
            } catch (e: Exception) {
                // A Keystore or network failure is shown in Settings, never thrown at the app: a paired
                // user's every launch would crash, with no way in to unpair.
                if (e is kotlinx.coroutines.CancellationException) throw e
                _status.value = SyncStatus.Unavailable(e.message ?: "Sync couldn't start")
            }
        }
    }

    private suspend fun startNow() = kotlinx.coroutines.coroutineScope {
        run {
            // The name other devices see, from the phone's model, set once (Settings can change it later).
            if (db.sync().meta("deviceName") == null) repos.sync.setDeviceName(Build.MODEL ?: "Android phone")
            val identity = identity()
            if (db.sync().peers().isEmpty()) return@coroutineScope
            val paired = db.sync().observePeers().stateIn(this)
            val c = SyncCoordinator(
                repos, db, store, images,
                discovery = NsdDiscovery(context),
                listen = { com.iambishistha.omanote.data.sync.listenForSync(identity, trusted = { paired.value.map { it.certSha256 }.toSet() }) },
                connect = { found, peer -> TlsChannel.connect(identity, found.host, found.port, peer.certSha256) },
                clock = clock::now,
                files = files,
                onOpenLink = { peer, url -> arrived.trySend(LinkIn(peer.name, url)) },
            )
            coordinator = c
            // On this job, so stopping it can't leave the coordinator running.
            c.start(this@coroutineScope)
            launch { c.status.collect { _status.value = it } }
            launch { c.connected.collect { _connected.value = it } }
            launch { c.takesLinks.collect { _takesLinks.value = it } }
        }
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

    override fun localAddress(): String? = localNetworkAddress(context)

    /** After a new pairing, an unpairing or a choice: reconnect with the current list of devices. */
    override fun restart() { stop(); start() }

    /** After a long time apart: whose copy wins on the next connection with [peerId]. */
    override fun choose(peerId: String, recopy: com.iambishistha.omanote.data.sync.Recopy) {
        val c = coordinator ?: return
        scope.launch {
            c.choose(peerId, recopy)
            _status.value = SyncStatus.Idle
            // Reconnect so the choice is used now.
            c.stop()
            c.start(scope)
        }
    }

    /** Stops syncing with [peerId] on this device; the other is told if it's connected, or else can't connect any more. */
    override fun unpair(peerId: String) {
        scope.launch {
            com.iambishistha.omanote.data.transfer.cancelOpenFiles(db, repos, peerId)
            files?.tidy(peerId)
            coordinator?.sayUnpaired(peerId)
            db.sync().deletePeer(peerId)
            restart()
        }
    }
}
