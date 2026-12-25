package com.iambishistha.omanote.desktop

import android.content.SharedPreferences
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.iambishistha.omanote.AppContainer
import com.iambishistha.omanote.AppPlatform
import com.iambishistha.omanote.AppReminders
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.desktopDatabase
import com.iambishistha.omanote.desktop.sync.DesktopSync
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.ReminderPrefs
import com.iambishistha.omanote.domain.SystemClock
import com.iambishistha.omanote.platform.FilePreferences
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** This build's version, as its packages are numbered (build.gradle.kts packageVersion). */
const val DESKTOP_VERSION = "1.2.0"

/** Where the desktop app keeps its data on this computer. */
fun defaultDataDir(): File = dataDir(System.getProperty("os.name").orEmpty(), System.getenv(), System.getProperty("user.home").orEmpty())

/**
 * Each system's place for an app's own data: `%APPDATA%\omanote` on Windows,
 * `~/Library/Application Support/omanote` on a Mac, and on Linux `~/.local/share/omanote`
 * (XDG_DATA_HOME when set), where the first desktop builds kept it.
 */
fun dataDir(osName: String, env: Map<String, String>, home: String): File = when {
    osName.startsWith("Windows", ignoreCase = true) ->
        File(env["APPDATA"]?.takeIf { it.isNotBlank() } ?: "$home/AppData/Roaming", "omanote")
    osName.startsWith("Mac", ignoreCase = true) -> File("$home/Library/Application Support", "omanote")
    else -> File(env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "omanote")
}

/** The desktop's container: the same database file the first desktop cut used. */
fun desktopContainer(dir: File, clock: Clock = SystemClock): AppContainer {
    dir.mkdirs()
    return AppContainer(dir, clock, desktopDatabase(File(dir, "omanote.db")))
}

/**
 * The desktop under the shared app (spec 2026-11-27-shared-ui-desktop-parity-design.md): settings
 * in properties files beside the database, sync over JmDNS with a key file, no reminders yet.
 */
class DesktopPlatform(
    private val dir: File,
    private val notifier: com.iambishistha.omanote.desktop.reminders.ReminderNotifier = com.iambishistha.omanote.desktop.reminders.notifierFor(System.getProperty("os.name").orEmpty()),
    /** The user's home folder, where received files go. */
    private val home: File = File(System.getProperty("user.home").orEmpty()),
) : AppPlatform {
    private val stores = ConcurrentHashMap<String, FilePreferences>()

    override val filesDir: File get() = dir
    /** The installed app's version (jpackage sets it); when run from the repo, this build's. */
    override val version: String = System.getProperty("jpackage.app-version") ?: DESKTOP_VERSION

    /** One store per name, shared by everyone who asks, so two holders never overwrite each other. */
    override fun preferences(name: String): SharedPreferences = stores.getOrPut(name) { FilePreferences(File(dir, "$name.properties")) }

    override fun databaseBytes(): Long = listOf("omanote.db", "omanote.db-wal", "omanote.db-shm").sumOf { File(dir, it).length() }

    /** Reminders while the app is open, as desktop notifications (see [com.iambishistha.omanote.desktop.reminders.DesktopReminders]). */
    override fun reminders(db: OmanoteDb, prefs: () -> ReminderPrefs, clock: Clock): AppReminders =
        com.iambishistha.omanote.desktop.reminders.DesktopReminders(db, prefs, clock, notifier)

    override fun sync(container: AppContainer, onTodosChanged: suspend (Collection<String>) -> Unit) =
        DesktopSync(container, dir, files = com.iambishistha.omanote.data.transfer.FileTransfers(container.db, container.repos, fileAccess(), fileInbox(container), container.clock::now), onTodosChanged = onTodosChanged)

    override fun fileAccess() = com.iambishistha.omanote.desktop.files.DesktopFileAccess()

    override fun fileShelf(container: AppContainer) = com.iambishistha.omanote.desktop.files.DesktopFileShelf(container.db)

    override val receivedFolder get() = File(home, "omanote")

    override fun copiedFiles(): List<String> = com.iambishistha.omanote.platform.filesIn(runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull())

    /** ~/omanote, unless another folder is chosen in Settings (read each time, so a change counts at once). */
    override fun fileInbox(container: AppContainer) = com.iambishistha.omanote.data.transfer.PlainFileInbox(receivedFolder) {
        preferences("omanote.settings").getString(com.iambishistha.omanote.data.prefs.UserSettingsStore.FILES_FOLDER, null)?.takeIf { it.isNotBlank() }?.let(::File)
    }

    override fun calendarSignIn(container: AppContainer) = com.iambishistha.omanote.desktop.calendar.DesktopGoogleSignIn(
        File(dir, "google-sign-in"), com.iambishistha.omanote.desktop.calendar.GoogleClient.fromBuild(), okhttp3.OkHttpClient(), openBrowser = ::openWithSystem,
    )

    override fun practiceDatabase(): OmanoteDb =
        Room.inMemoryDatabaseBuilder<OmanoteDb>().setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()

    private val photo by lazy { com.iambishistha.omanote.data.profile.DesktopProfilePhoto(dir) }

    /** The profile photo, kept on this computer (as the phone keeps its own). */
    override fun profilePhoto() = photo
}
