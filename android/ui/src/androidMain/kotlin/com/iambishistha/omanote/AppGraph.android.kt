package com.iambishistha.omanote

import android.content.Context
import androidx.room.Room
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.profile.ProfilePhoto
import com.iambishistha.omanote.data.transfer.FileTransfers
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.ReminderPrefs
import com.iambishistha.omanote.domain.SystemClock
import com.iambishistha.omanote.system.files.AndroidFileAccess
import com.iambishistha.omanote.system.files.AndroidFileInbox
import com.iambishistha.omanote.system.reminders.AlarmScheduler
import com.iambishistha.omanote.system.sync.SyncRunner

/** The phone's container: the app's Room database in its own data folder. */
fun AppContainer(
    context: Context,
    clock: Clock = SystemClock,
    db: OmanoteDb = Room.databaseBuilder(context.applicationContext, OmanoteDb::class.java, "omanote.db").build(),
): AppContainer = AppContainer(context.filesDir, clock, db)

/** The phone's graph. */
fun AppGraph(context: Context, container: AppContainer): AppGraph = AppGraph(AndroidPlatform(context.applicationContext), container)

/** The phone's reminder scheduler (alarms and notifications). */
val AppGraph.alarmScheduler: AlarmScheduler get() = reminders as AlarmScheduler

/** The phone's sync runner (NSD and the Keystore key). */
val AppGraph.syncRunner: SyncRunner get() = sync as SyncRunner

/** The phone's Google sign-in, for the activity that shows its sheet. */
val AppGraph.googleSignIn get() = calendarSignIn as com.iambishistha.omanote.system.calendar.AndroidGoogleSignIn

/** The phone's profile photo (a square JPEG, shown as a Bitmap). */
val AppGraph.profilePhoto: ProfilePhoto get() = profilePhotoFiles as ProfilePhoto

class AndroidPlatform(private val context: Context) : AppPlatform {
    override val filesDir get() = context.filesDir
    override val version: String = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    override fun preferences(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    override fun databaseBytes() = listOf("omanote.db", "omanote.db-wal", "omanote.db-shm").sumOf { context.getDatabasePath(it).length() }
    override fun reminders(db: OmanoteDb, prefs: () -> ReminderPrefs, clock: Clock) = AlarmScheduler(context, db, prefs, clock)
    override fun sync(container: AppContainer, onTodosChanged: suspend (Collection<String>) -> Unit) =
        SyncRunner(context, container.db, container.repos, container.images, container.clock, container.scope, onTodosChanged = onTodosChanged,
            files = FileTransfers(container.db, container.repos, fileAccess(), fileInbox(container), container.clock::now))
    override fun fileAccess() = AndroidFileAccess(context)
    override fun fileShelf(container: AppContainer) = com.iambishistha.omanote.system.files.AndroidFileShelf(context)
    override fun fileInbox(container: AppContainer) = AndroidFileInbox(context)
    override fun calendarSignIn(container: AppContainer) = com.iambishistha.omanote.system.calendar.AndroidGoogleSignIn(context) {
        container.db.calendar().state().firstOrNull { it.key == "address" }?.value
    }
    override fun practiceDatabase(): OmanoteDb = Room.inMemoryDatabaseBuilder(context, OmanoteDb::class.java).build()
    override fun profilePhoto() = ProfilePhoto(context.filesDir)
}
