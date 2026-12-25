package com.iambishistha.omanote

import android.content.SharedPreferences
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.todo.ReminderSync
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.ReminderPrefs
import com.iambishistha.omanote.system.sync.SyncHost
import java.io.File

/**
 * What [AppGraph] needs from the platform it runs on: the phone (Context, alarms, NSD, the
 * Keystore) or the desktop (a data folder, JmDNS, a key file). Spec
 * 2026-11-27-shared-ui-desktop-parity-design.md §2.
 */
interface AppPlatform {
    /** Where the app keeps its files (images, the profile photo, the crash log). */
    val filesDir: File

    /** The app's version, for the crash log and Settings. */
    val version: String

    /** A named settings store (SharedPreferences on Android; a properties file on desktop). */
    fun preferences(name: String): SharedPreferences

    /** The database's size on disk, for Settings → Storage. */
    fun databaseBytes(): Long

    /** Reminders: Android's alarm scheduler; none on desktop yet. */
    fun reminders(db: OmanoteDb, prefs: () -> ReminderPrefs, clock: Clock): AppReminders

    /** Direct sync on this platform. */
    fun sync(container: AppContainer, onTodosChanged: suspend (Collection<String>) -> Unit): SyncHost

    /** Reading files to send; null where the platform can't yet. */
    fun fileAccess(): com.iambishistha.omanote.data.transfer.FileAccess? = null

    /** Where received files go; null where the platform can't yet. */
    fun fileInbox(container: AppContainer): com.iambishistha.omanote.data.transfer.FileInbox? = null

    /** Opening, moving and deleting files on this device; null where the platform can't yet. */
    fun fileShelf(container: AppContainer): com.iambishistha.omanote.data.files.FileShelf? = null

    /** Signing in to Google for the calendar; null where the platform can't. */
    fun calendarSignIn(container: AppContainer): com.iambishistha.omanote.system.calendar.CalendarSignIn? = null

    /** Files copied in the computer's file manager, ready to paste; none for copied text. */
    fun copiedFiles(): List<String> = emptyList()

    /** Where received files go unless Settings names another folder; null where that can't be chosen. */
    val receivedFolder: java.io.File? get() = null

    /** A fresh in-memory database, for the walkthrough's practice session. */
    fun practiceDatabase(): OmanoteDb

    /** The profile photo's files, for export and import; null where there's none (desktop). */
    fun profilePhoto(): ProfilePhotoFiles?
}

/** Reminders as the graph uses them: re-plan some todos, or all of them (after a settings change or a boot). */
interface AppReminders : ReminderSync {
    suspend fun rescheduleAll()
}

/** The profile photo as export and import see it. */
interface ProfilePhotoFiles {
    suspend fun load()
    fun savedFile(): File?
    suspend fun setFromBytes(bytes: ByteArray): Boolean
}
