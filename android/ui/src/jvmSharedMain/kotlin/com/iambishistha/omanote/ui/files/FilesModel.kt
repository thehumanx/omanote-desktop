package com.iambishistha.omanote.ui.files

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.FileShelf
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.data.transfer.FileAccess
import com.iambishistha.omanote.data.transfer.FileActions
import com.iambishistha.omanote.data.transfer.FileTransfers
import com.iambishistha.omanote.data.transfer.PickedFile
import com.iambishistha.omanote.domain.FileSend
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.domain.fileSends
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** The Files page: what's still on its way, then every other send by day; newest first in both. */
data class FilesState(val active: List<FileSend>, val days: List<Pair<String, List<FileSend>>>, val loading: Boolean) {
    val isEmpty: Boolean get() = active.isEmpty() && days.isEmpty()
}

fun filesState(files: List<SentFile>): FilesState {
    val (active, rest) = fileSends(files).asReversed().partition { s -> s.files.any { it.state == SentFile.OPEN } }
    return FilesState(active, rest.groupBy { it.dateKey }.toList().sortedByDescending { it.first }, loading = false)
}

/** Files on the canvas and on the Files page (spec 2026-12-24-file-sending). */
class FilesModel(
    db: OmanoteDb,
    repos: Repositories,
    private val actions: FileActions,
    private val access: FileAccess?,
    private val shelf: FileShelf?,
    transfers: FileTransfers?,
    private val scope: CoroutineScope,
    peers: Flow<List<PeerEntity>> = flowOf(emptyList()),
    private val say: (String) -> Unit = {},
) {
    val state: StateFlow<FilesState> = repos.files.observeLive().map(::filesState)
        .stateIn(scope, SharingStarted.Eagerly, FilesState(emptyList(), emptyList(), loading = true))

    private val gone = MutableStateFlow(emptySet<String>())

    val facts: StateFlow<FileFacts> = combine(
        combine(db.files().observeTransfers(), db.files().observePlaces()) { t, p -> t.associateBy { it.fileId } to p.associateBy { it.fileId } },
        transfers?.progress ?: flowOf(emptyMap()),
        transfers?.canTake ?: flowOf(emptyMap()),
        gone, peers,
    ) { (moved, places), progress, canTake, gone, peers -> FileFacts(repos.sync.deviceId(), moved, progress, canTake, places.mapValues { it.value.location }, gone, peers, places) }
        .stateIn(scope, SharingStarted.Eagerly, FileFacts())

    /** What's moving now, for everywhere but the cards. */
    val moving: StateFlow<MovingFiles?> = combine(state, facts) { s, f -> movingFiles(s.active, f) }.stateIn(scope, SharingStarted.Eagerly, null)

    fun view(send: FileSend): SendView = sendView(send, facts.value)

    /** One card's view, changing only when that card does. */
    fun views(send: FileSend): Flow<SendView> = facts.map { sendView(send, it) }.distinctUntilChanged()

    /** Runs [use] on a file that's still where it was left; otherwise its card says it isn't. */
    private fun withFile(file: SentFile, use: suspend (FileShelf, String) -> Unit) = scope.launch {
        val shelf = shelf ?: return@launch
        val at = facts.value.places[file.id]
        if (at != null && shelf.exists(at)) {
            gone.update { it - file.id }
            use(shelf, at)
        } else {
            gone.update { it + file.id }
            // A received file's card says so itself; the card of one sent from here says where it went.
            if (file.fromDevice == facts.value.self) say("${file.name} has been moved or deleted here")
        }
    }

    fun open(file: SentFile) = withFile(file) { shelf, at -> if (!shelf.open(at, file.mimeType)) say("No app here opens ${file.name}") }

    fun showInFolder(file: SentFile) = withFile(file) { shelf, at -> shelf.showInFolder(at) }

    fun moveTo(file: SentFile, folder: File) = withFile(file) { shelf, _ ->
        say(if (shelf.moveTo(file.id, folder)) "Moved to ${folder.name}" else "Couldn't move it to ${folder.name}")
    }

    /** Deletes a file that arrived here, on this device only. Never one sent from here: that's your original. */
    fun deleteFile(file: SentFile) = withFile(file) { shelf, at ->
        if (file.toDevice != facts.value.self) return@withFile
        // It's for good, so only what arrived: not one edited since, or another file under its name.
        if (facts.value.asArrived[file.id]?.let { shelf.unchanged(it) } != true) say("${file.name} has changed since it arrived, so omanote left it. Delete it from its folder.")
        else if (shelf.delete(at)) actions.forgetPlace(file.id) else say("Couldn't delete ${file.name}")
    }

    fun cancel(send: FileSend) = scope.launch { send.files.forEach { actions.cancel(it.id) } }
    fun cancel(file: SentFile) = scope.launch { actions.cancel(file.id) }

    /** [onRemoved] is told whether files still on their way were cancelled with it, and how to undo it. */
    fun remove(send: FileSend, onRemoved: (cancelled: Boolean, undo: () -> Unit) -> Unit) = scope.launch {
        actions.removeCard(send.sendId)
        onRemoved(send.files.any { it.state == SentFile.OPEN }) { scope.launch { actions.restoreCard(send.sendId) } }
    }

    fun tryAgain(file: SentFile) = scope.launch { actions.retry(file.id) }

    /** The original couldn't be found: [location] goes in its place. */
    fun pickAgain(fileId: String, location: String) = scope.launch {
        val stat = access?.stat(location)
        if (stat == null) say("omanote couldn't read that file.") else { gone.update { it - fileId }; actions.pickAgain(fileId, PickedFile(location, stat)) }
    }
}
