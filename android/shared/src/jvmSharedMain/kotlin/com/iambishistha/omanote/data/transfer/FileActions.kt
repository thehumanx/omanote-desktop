package com.iambishistha.omanote.data.transfer

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.domain.randomId

/** A file chosen to send: where it is and what it's like. */
data class PickedFile(val location: String, val stat: FileStat)

/**
 * Sending, cancelling and removing files (spec 2026-12-24-file-sending). These only change cards and
 * this device's notes about them; [FileTransfers] sees the change and moves the files.
 */
class FileActions(private val db: OmanoteDb, private val repos: Repositories, private val clock: Clock) {
    /** Sends [files] together, as one card on [dateKey]. Returns their send id. */
    suspend fun send(files: List<PickedFile>, toDevice: String, dateKey: String): String = db.transaction {
        val sendId = randomId()
        val self = repos.sync.deviceId()
        val now = clock.now()
        files.forEachIndexed { i, f ->
            val id = randomId()
            db.files().upsertPlace(FilePlaceEntity(id, f.location, f.stat.size, f.stat.modifiedAt))
            // A millisecond apart, so they go (and show) in the order they were picked.
            repos.files.upsert(SentFile(id, sendId, f.stat.name, f.stat.mimeType, f.stat.size, self, toDevice, createdAt = now + i, createdDateKey = dateKey))
        }
        sendId
    }

    /** No effect once it has arrived. */
    suspend fun cancel(fileId: String) = db.transaction {
        repos.files.get(fileId)?.takeIf { it.state == SentFile.OPEN }?.let { repos.files.upsert(it.copy(state = SentFile.CANCELLED)) }
        Unit
    }

    /** Takes a card off both devices, to Trash. Files still waiting are cancelled; ones that arrived stay where they are. */
    suspend fun removeCard(sendId: String) = db.transaction {
        val at = clock.now()
        for (f in db.files().bySend(sendId)) {
            cancel(f.row.id)
            repos.files.softDelete(f.row.id, at)
        }
    }

    /** Undoes [removeCard]. A cancelled file stays cancelled: the other device may have dropped its part. */
    suspend fun restoreCard(sendId: String) = db.transaction { for (f in db.files().bySend(sendId)) repos.files.restore(f.row.id) }

    /** The original couldn't be found: sends [file] in its place. */
    suspend fun pickAgain(fileId: String, file: PickedFile) = db.transaction {
        val card = repos.files.get(fileId) ?: return@transaction
        db.files().upsertPlace(FilePlaceEntity(fileId, file.location, file.stat.size, file.stat.modifiedAt))
        db.files().deleteTransfers(listOf(fileId))
        // The changed card is what makes the other device ask again.
        repos.files.upsert(card.copy(name = file.stat.name, mimeType = file.stat.mimeType, size = file.stat.size, state = SentFile.OPEN))
        Unit
    }

    /** Tries a stopped file again, keeping what has already arrived. */
    suspend fun retry(fileId: String) = db.transaction {
        db.files().transfersOf(fileId).forEach { db.files().upsertTransfer(it.copy(problem = null)) }
        repos.files.get(fileId)?.takeIf { it.state == SentFile.OPEN }?.let { repos.files.upsert(it) }
        Unit
    }

    /** The file was deleted from this device. */
    suspend fun forgetPlace(fileId: String) = db.files().deletePlaces(listOf(fileId))

    /** Unpaired: nothing more goes to or comes from [deviceId]. */
    suspend fun cancelAllFor(deviceId: String) = cancelOpenFiles(db, repos, deviceId)
}

/** Cancels every file still on its way between this device and [deviceId] (or anyone, when that's this device's own id). */
suspend fun cancelOpenFiles(db: OmanoteDb, repos: Repositories, deviceId: String) = db.transaction {
    val self = repos.sync.deviceId()
    // Cards are on every paired device: what goes between two others is theirs to stop.
    for (f in db.files().openTo(deviceId) + db.files().openFrom(deviceId)) if (f.row.fromDevice == self || f.row.toDevice == self) repos.files.upsert(f.row.copy(state = SentFile.CANCELLED))
}
