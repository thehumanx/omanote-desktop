package com.iambishistha.omanote.system.sync

import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.data.sync.Recopy
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.data.transfer.FileTransfers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** A page [from] (a device's name) sent to open here. */
data class LinkIn(val from: String, val url: String)

private val NO_DEVICES: StateFlow<Set<String>> = MutableStateFlow(emptySet())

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

    /** The [connected] devices that open links sent to them. */
    val takesLinks: StateFlow<Set<String>> get() = NO_DEVICES

    /** Pages a paired device sent to open here. One that comes while nothing listens waits; a newer one takes its place. */
    val linksIn: Flow<LinkIn> get() = emptyFlow()

    /** Opens a page on a paired device; false when it couldn't be sent. */
    suspend fun openLink(peerId: String, url: String): Boolean = false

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
