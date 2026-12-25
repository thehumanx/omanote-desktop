package com.iambishistha.omanote

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.trash.TrashPurger
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** The app's one hand-written dependency container: the database and its repositories. */
class AppContainer(
    filesDir: File,
    val clock: Clock = SystemClock,
    val db: OmanoteDb,
) {
    val repos = Repositories(db, clock)
    val images = ImageStore(File(filesDir, "images"), db, clock)

    /** Sending files to a paired device: cards only, the sync moves them. */
    val files = com.iambishistha.omanote.data.transfer.FileActions(db, repos, clock)

    /** Lives as long as the process: background work the app starts and doesn't wait for. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Once per app start, off the main thread: empties the 30-day trash, then gives anything saved
     * before sync existed (or by an import) a change number, so a paired device receives it.
     */
    fun start() {
        scope.launch {
            runCatching { repos.sync.ensureDeviceId() }
            runCatching { TrashPurger(db, images, clock).purge() }
            runCatching { repos.sync.backfill() }
        }
    }
}
