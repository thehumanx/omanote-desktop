package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.transfer.cancelOpenFiles

/**
 * Checks this install's sync key ([certSha256]) against the one the database last knew. A database
 * restored from a backup onto another install (a new phone, a reinstall) comes without its key, so
 * it mustn't carry on as the same device: it takes a new device id and forgets its paired devices
 * (they'd reject the new key anyway; pair again). Returns true when that happened.
 */
suspend fun checkSyncIdentity(db: OmanoteDb, repos: Repositories, certSha256: String): Boolean {
    val known = db.sync().meta(KEY_CERT)
    if (known == certSha256) return false
    if (known == null) {
        db.sync().setMeta(SyncMetaEntity(KEY_CERT, certSha256))
        return false
    }
    // Nobody will ask the old id for its waiting files.
    cancelOpenFiles(db, repos, repos.sync.deviceId())
    db.transaction {
        db.sync().deleteAllPeers()
        db.sync().setMeta(SyncMetaEntity(KEY_CERT, certSha256))
    }
    repos.sync.resetDeviceId()
    return true
}

private const val KEY_CERT = "certSha256"
