package com.iambishistha.omanote.system.sync

import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.data.sync.Recopy
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.data.transfer.FileTransfers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Direct sync as the screens see it: the phone's runner (NSD, the Keystore key) and the desktop's
 * (JmDNS, a key file) both are one.
 */
interface SyncHost {
    val status: StateFlow<SyncStatus>
    val connected: StateFlow<Set<String>>
    /** The paired devices, for Settings → Sync. */
    val peers: Flow<List<PeerEntity>>

    /** Files on their way; null on a platform that can't send them yet. */
    val files: FileTransfers? get() = null

    /** Pairing uses the same key the sync does. */
    suspend fun pairing(): Pairing

    /** This device's address on the Wi-Fi, for its pairing code; null when it's on none. */
    fun localAddress(): String?

    /** The port a pairing code listens on (0: any free port; the desktop uses a fixed one for its firewall). */
    val pairPort: Int get() = 0

    fun start()
    fun stop()
    fun restart()
    fun choose(peerId: String, recopy: Recopy)
    fun unpair(peerId: String)
}
