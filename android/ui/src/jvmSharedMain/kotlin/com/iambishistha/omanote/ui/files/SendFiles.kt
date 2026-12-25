package com.iambishistha.omanote.ui.files

import com.iambishistha.omanote.data.files.shareFiles
import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.data.transfer.FileAccess
import com.iambishistha.omanote.data.transfer.FileActions
import com.iambishistha.omanote.data.transfer.PickedFile
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.platform.forDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/** Which device files go to: asked only when there's more than one. */
sealed interface SendStep {
    data object PairFirst : SendStep
    data class Choose(val peers: List<PeerEntity>) : SendStep
    data class Send(val peerId: String) : SendStep
}

fun sendStep(peers: List<PeerEntity>): SendStep = when (peers.size) {
    0 -> SendStep.PairFirst
    1 -> SendStep.Send(peers.single().deviceId)
    else -> SendStep.Choose(peers)
}

/** What sending is waiting on the person for. */
sealed interface Asking {
    /** Nothing is paired: pairing opens. */
    data object Pair : Asking
    data class Which(val count: Int, val devices: List<Device>) : Asking
    data class Device(val id: String, val name: String, val connected: Boolean)
}

/**
 * Sends files that were picked, dropped, pasted or shared (spec 2026-12-24-file-sending): together
 * they're one card, on today whatever day is open. Lives with the app, so a rotation keeps the question.
 */
class SendFiles(
    private val actions: FileActions,
    private val access: FileAccess?,
    private val peers: Flow<List<PeerEntity>>,
    private val connected: StateFlow<Set<String>>,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val lookForMs: Long = 10_000,
    private val say: (String) -> Unit,
) {
    private val _asking = MutableStateFlow<Asking?>(null)
    val asking: StateFlow<Asking?> = _asking.asStateFlow()

    /** What to do with the files asked about, once a device is chosen; null when it's closed. */
    private var answer: ((String?) -> Unit)? = null

    /** "Send files": the picker, or pairing when there's no one to send to. */
    fun start(pick: () -> Unit) {
        scope.launch { if (peers.first().isEmpty()) ask(Asking.Pair) else pick() }
    }

    /** Files where they are: content addresses on the phone, paths on the computer. */
    fun send(locations: List<String>) {
        scope.launch {
            val files = read(locations)
            if (files.isEmpty()) return@launch
            to(files.size) { peer ->
                if (peer != null) {
                    actions.send(files, peer.deviceId, today())
                    say(if (peer.deviceId in connected.value) sending(files.size) else "Waiting for ${nameOf(peer)}")
                }
            }
        }
    }

    /**
     * Files another app shared. Without [lastingAccess] they can only go while omanote is open, so a
     * device that's away can't get them later. [done] runs when nothing here needs them any more.
     */
    fun share(locations: List<String>, lastingAccess: Boolean, done: suspend () -> Unit) {
        scope.launch {
            val files = read(locations)
            if (files.isEmpty()) { done(); return@launch }
            to(files.size) { peer ->
                if (peer != null) shareFiles(files.size, lastingAccess, peer.deviceId, connected, nameOf(peer), lookForMs, say) { actions.send(files, peer.deviceId, today()) }
                done()
            }
        }
    }

    fun choose(deviceId: String) = answered(deviceId)
    fun dismiss() = answered(null)

    private fun answered(deviceId: String?) {
        val then = answer
        answer = null
        _asking.value = null
        then?.invoke(deviceId)
    }

    private fun ask(asking: Asking, then: (String?) -> Unit = {}) {
        answer?.invoke(null) // a second send takes the first one's place
        answer = then
        _asking.value = asking
    }

    private suspend fun to(count: Int, then: suspend (PeerEntity?) -> Unit) {
        val all = peers.first()
        when (val step = sendStep(all)) {
            SendStep.PairFirst -> { ask(Asking.Pair); then(null) }
            is SendStep.Send -> then(all.single())
            is SendStep.Choose -> ask(Asking.Which(count, step.peers.map { Asking.Device(it.deviceId, it.name, it.deviceId in connected.value) })) { id ->
                scope.launch { then(step.peers.firstOrNull { it.deviceId == id }) }
            }
        }
    }

    private suspend fun read(locations: List<String>): List<PickedFile> {
        val (folders, others) = locations.distinct().partition { File(it).isDirectory }
        if (folders.isNotEmpty()) say("omanote sends files, not folders yet.")
        val files = others.mapNotNull { at -> access?.stat(at)?.let { PickedFile(at, it) } }
        val unread = others.size - files.size
        if (unread > 0) say(if (unread == 1) "omanote couldn't read that file." else "omanote couldn't read $unread files.")
        return files
    }

    private suspend fun nameOf(peer: PeerEntity) = deviceName(peer.deviceId, peers.first())
    private fun today() = toDateKey(clock.now(), clock.zone)
}

internal fun sending(count: Int) = if (count == 1) "Sending 1 file" else "Sending $count files"

/** "your phone", from the computer; "your computer", from the phone. */
internal val otherDevice: String get() = forDevice("your computer", "your phone")
