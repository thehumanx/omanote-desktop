package com.iambishistha.omanote.ui.files

import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.data.transfer.FilePlaceEntity
import com.iambishistha.omanote.data.transfer.FileProblem
import com.iambishistha.omanote.data.transfer.FileProgress
import com.iambishistha.omanote.data.transfer.FileTransferEntity
import com.iambishistha.omanote.domain.FileSend
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.platform.isDesktop
import java.util.Locale

/** How a file is doing, as its card says it. */
sealed interface FileStatus {
    data object Waiting : FileStatus
    /** [percent] is null when the file's size isn't known. */
    data class Sending(val percent: Int?, val done: Long, val secondsLeft: Long?) : FileStatus
    data object Delivered : FileStatus
    data object Missing : FileStatus
    data object NoRoom : FileStatus
    data object NoFolder : FileStatus
    /** Edited every time it was being sent. */
    data object Changing : FileStatus
    /** The receiving device wouldn't save it. */
    data object Refused : FileStatus
    data object Cancelled : FileStatus
    data object NeedsUpdate : FileStatus
    /** It arrived here, and has been moved or deleted since. */
    data object Gone : FileStatus

    /** Someone has to do something before it can go on. */
    val isProblem: Boolean get() = this is Missing || this is NoRoom || this is NoFolder || this is Changing || this is Refused || this is NeedsUpdate
}

enum class FileAction(val label: String) { OPEN("Open"), SHOW_IN_FOLDER("Show in folder"), PICK_AGAIN("Pick again"), TRY_AGAIN("Try again") }

fun fileStatus(file: SentFile, transfer: FileTransferEntity?, progress: FileProgress?, peerCanTakeFiles: Boolean?): FileStatus = when {
    file.state == SentFile.CANCELLED -> FileStatus.Cancelled
    file.state == SentFile.DELIVERED -> FileStatus.Delivered
    progress != null -> sending(progress.done, progress.total, progress.bytesPerSecond)
    transfer?.problem == FileProblem.MISSING -> FileStatus.Missing
    transfer?.problem == FileProblem.NO_ROOM -> FileStatus.NoRoom
    transfer?.problem == FileProblem.NO_FOLDER -> FileStatus.NoFolder
    transfer?.problem == FileProblem.CHANGING -> FileStatus.Changing
    transfer?.problem == FileProblem.REFUSED -> FileStatus.Refused
    peerCanTakeFiles == false -> FileStatus.NeedsUpdate
    else -> FileStatus.Waiting
}

private fun sending(done: Long, total: Long?, perSecond: Long?): FileStatus.Sending {
    val percent = total?.takeIf { it > 0 }?.let { (done * 100 / it).toInt().coerceIn(0, 100) }
    val left = if (total != null && total > done && perSecond != null && perSecond > 0) (total - done + perSecond - 1) / perSecond else null
    return FileStatus.Sending(percent, done, left)
}

/** [otherDevice]: "your computer", or its name when several are paired. */
fun statusText(status: FileStatus, sentFromHere: Boolean, otherDevice: String): String = when (status) {
    FileStatus.Waiting -> "Waiting for $otherDevice"
    is FileStatus.Sending -> listOfNotNull(status.percent?.let { "$it%" } ?: "${fileSize(status.done)} so far", status.secondsLeft?.let(::timeLeft)).joinToString(" · ")
    FileStatus.Delivered -> if (sentFromHere) "On $otherDevice" else "From $otherDevice"
    FileStatus.Missing -> if (sentFromHere) "Can't find this file" else "Can't be found on $otherDevice"
    FileStatus.NoRoom -> if (sentFromHere) "Not enough space on $otherDevice" else "Not enough space"
    FileStatus.NoFolder -> "The folder for received files isn't there"
    FileStatus.Changing -> if (sentFromHere) "Still being changed" else "Still being changed on $otherDevice"
    FileStatus.Refused -> if (sentFromHere) "Couldn't be saved on $otherDevice" else "Couldn't be saved"
    FileStatus.Cancelled -> "Cancelled"
    FileStatus.NeedsUpdate -> "Update omanote on $otherDevice to send files"
    FileStatus.Gone -> "Moved or deleted"
}

private fun timeLeft(seconds: Long): String {
    val minutes = (seconds + 59) / 60
    return when {
        seconds < 15 -> "a few seconds left"
        seconds < 60 -> "under 1 min left"
        minutes < 60 -> "$minutes min left"
        minutes % 60 == 0L -> "${minutes / 60} h left"
        else -> "${minutes / 60} h ${minutes % 60} min left"
    }
}

/** "820 KB", "2.1 MB", "48 MB". */
fun fileSize(bytes: Long): String {
    if (bytes < 1_000) return "$bytes B"
    if (bytes < 999_500) return "${(bytes + 500) / 1_000} KB"
    val (n, unit) = if (bytes < 999_500_000) bytes / 1e6 to "MB" else bytes / 1e9 to "GB"
    return String.format(Locale.US, if (n < 9.95) "%.1f %s" else "%.0f %s", n, unit)
}

/** What a card is called: the file's name, or what it holds. */
fun sendTitle(files: List<SentFile>): String = when {
    files.size == 1 -> files[0].name
    files.all { it.isPicture } -> "${files.size} photos"
    files.all { it.mimeType.startsWith("video/") } -> "${files.size} videos"
    else -> "${files.size} files"
}

val SentFile.isPicture: Boolean get() = mimeType.startsWith("image/")

/** What this device knows about its files, beside the cards themselves. */
data class FileFacts(
    val self: String = "",
    val transfers: Map<String, FileTransferEntity> = emptyMap(),
    val progress: Map<String, FileProgress> = emptyMap(),
    val canTake: Map<String, Boolean> = emptyMap(),
    /** Where each file is on this device. */
    val places: Map<String, String> = emptyMap(),
    /** Files that weren't where they were left. */
    val gone: Set<String> = emptySet(),
    val peers: List<PeerEntity> = emptyList(),
    /** What each was like when it was put there. */
    val asArrived: Map<String, FilePlaceEntity> = emptyMap(),
)

data class FileView(val file: SentFile, val status: FileStatus, val line: String, val action: FileAction?, val place: String?) {
    val warn: Boolean get() = status.isProblem
    val off: Boolean get() = status == FileStatus.Cancelled
}

/** A card, ready to draw. */
data class SendView(
    val send: FileSend,
    val sentFromHere: Boolean,
    val otherDevice: String,
    val title: String,
    val line: String,
    val warn: Boolean,
    val off: Boolean,
    /** 0 to 1 while it moves. */
    val progress: Float?,
    val action: FileAction?,
    val files: List<FileView>,
) {
    val unfinished: Boolean get() = send.files.any { it.state == SentFile.OPEN }
    val photos: Boolean get() = files.size > 1 && files.all { it.file.isPicture }
}

/** "your computer", or a device's name when several are paired. */
fun deviceName(deviceId: String, peers: List<PeerEntity>, onComputer: Boolean = isDesktop): String =
    peers.takeIf { it.size > 1 }?.firstOrNull { it.deviceId == deviceId }?.name ?: if (onComputer) "your phone" else "your computer"

fun sendView(send: FileSend, facts: FileFacts, onComputer: Boolean = isDesktop): SendView {
    val first = send.files.first()
    // Cards are on every paired device. One between two others says where it went, like one sent from here.
    val between = facts.self != first.fromDevice && facts.self != first.toDevice
    val fromHere = first.fromDevice == facts.self || between
    val peer = if (fromHere) first.toDevice else first.fromDevice
    val other = if (between) facts.peers.firstOrNull { it.deviceId == peer }?.name ?: "another device" else deviceName(peer, facts.peers, onComputer)
    val files = send.files.map { f ->
        val place = facts.places[f.id]
        var status = fileStatus(f, facts.transfers[f.id], facts.progress[f.id], if (fromHere) facts.canTake[peer] else null)
        if (status == FileStatus.Delivered && !fromHere && (place == null || f.id in facts.gone)) status = FileStatus.Gone
        FileView(f, status, line(f.size, status, fromHere, other), action(status, fromHere).takeIf { !between }, place)
    }
    val one = files.singleOrNull()
    val wanted = files.filter { it.status != FileStatus.Cancelled }
    val moving = wanted.any { it.status is FileStatus.Sending }
    val there = files.count { it.status == FileStatus.Delivered || it.status == FileStatus.Gone }
    val together = if (moving) togetherSending(wanted, facts) else null
    val same = files.map { it.status }.distinct().singleOrNull()
    return SendView(
        send, fromHere, other, sendTitle(send.files),
        line = when {
            one != null -> one.line
            together != null -> statusText(together, fromHere, other)
            same != null -> line(files.map { it.file.size }.reduce { a, b -> if (a == null || b == null) null else a + b }, same, fromHere, other)
            there > 0 -> "$there of ${files.size} ${if (fromHere) "on" else "from"} $other"
            else -> statusText(files.firstOrNull { it.warn }?.status ?: wanted.first().status, fromHere, other)
        },
        warn = files.any { it.warn },
        off = wanted.isEmpty(),
        progress = together?.let { s -> s.percent?.let { it / 100f } },
        action = when {
            one != null -> one.action
            onComputer && !fromHere && files.any { it.status == FileStatus.Delivered } -> FileAction.SHOW_IN_FOLDER
            else -> null
        },
        files = files,
    )
}

/** Problems speak for themselves; everything else says how big it is too. */
private fun line(size: Long?, status: FileStatus, fromHere: Boolean, other: String): String {
    val words = statusText(status, fromHere, other)
    return if (size == null || status.isProblem || status is FileStatus.Sending) words else "${fileSize(size)} · $words"
}

private fun action(status: FileStatus, fromHere: Boolean): FileAction? = when (status) {
    FileStatus.Delivered -> FileAction.OPEN.takeIf { !fromHere }
    FileStatus.Missing -> FileAction.PICK_AGAIN.takeIf { fromHere }
    FileStatus.NoRoom, FileStatus.NoFolder -> FileAction.TRY_AGAIN.takeIf { !fromHere }
    FileStatus.Changing, FileStatus.Refused -> FileAction.TRY_AGAIN
    else -> null
}

internal fun togetherSending(files: List<FileView>, facts: FileFacts): FileStatus.Sending {
    fun done(v: FileView) = if (v.file.state == SentFile.DELIVERED) v.file.size ?: 0 else facts.progress[v.file.id]?.done ?: facts.transfers[v.file.id]?.bytesDone ?: 0
    val total = files.map { facts.progress[it.file.id]?.total ?: it.file.size }.reduce { a, b -> if (a == null || b == null) null else a + b }
    return sending(files.sumOf(::done), total, files.mapNotNull { facts.progress[it.file.id]?.bytesPerSecond }.takeIf { it.isNotEmpty() }?.sum())
}
