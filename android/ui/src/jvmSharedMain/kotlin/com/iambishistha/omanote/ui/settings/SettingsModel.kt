package com.iambishistha.omanote.ui.settings

import com.iambishistha.omanote.data.io.Exporter
import com.iambishistha.omanote.data.io.ImportResult
import com.iambishistha.omanote.data.io.Importer
import com.iambishistha.omanote.data.prefs.UserSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream

/** What Settings does: saves preferences, exports and imports, and reports storage. */
class SettingsModel(
    val store: UserSettingsStore,
    private val exporter: Exporter,
    private val importer: Importer,
    private val scope: CoroutineScope,
    /** Pending reminders move when the lead changes (AlarmScheduler.rescheduleAll). */
    private val onRemindersChanged: suspend () -> Unit,
    /** (database bytes, image bytes). */
    val storageBytes: () -> Pair<Long, Long>,
    private val crashLog: com.iambishistha.omanote.system.crash.CrashLog? = null,
) {
    /** The crash log's text and when the last crash was, or null when there's none. */
    val crash = MutableStateFlow(readCrash())

    private fun readCrash(): Pair<String, Long?>? = crashLog?.read()?.let { it to crashLog.lastCrashAt() }

    fun clearCrashLog() {
        crashLog?.clear()
        crash.value = null
    }

    val settings = store.settings
    /** The last export or import's outcome, shown under its buttons. */
    val status = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    fun setThemeMode(mode: String) = store.update { it.copy(themeMode = mode) }
    fun setDisplayName(name: String) = store.update { it.copy(displayName = name.take(com.iambishistha.omanote.domain.MAX_NAME_LENGTH)) }
    fun setFontFamily(family: String) = store.update { it.copy(fontFamily = family) }
    fun setScene(scene: String) = store.update { it.copy(backgroundScene = scene) }
    fun setCompleteTodoOnRowClick(on: Boolean) = store.update { it.copy(completeTodoOnRowClick = on) }
    fun setOpenLinksInApp(on: Boolean) = store.update { it.copy(openLinksInApp = on) }
    fun setLinkStyle(style: String) = store.update { it.copy(linkStyle = style) }
    fun setEdgeBlur(on: Boolean) = store.update { it.copy(edgeBlur = on) }
    fun setShowFolderTitles(on: Boolean) = store.update { it.copy(showFolderTitles = on) }
    fun setSidebarStyle(style: String) = store.update { it.copy(sidebarStyle = style) }
    fun setSceneGrain(grain: String) = store.update { it.copy(sceneGrain = grain) }
    fun setTexture(texture: String) = store.update { it.copy(texture = texture) }

    fun setReminderLead(minutes: Int) {
        if (store.settings.value.reminderLeadMinutes == minutes) return
        store.update { it.copy(reminderLeadMinutes = minutes) }
        scope.launch { runCatching { onRemindersChanged() } }
    }

    fun setDefaultSnooze(minutes: Int) = store.update { it.copy(defaultSnoozeMinutes = minutes) }

    suspend fun exportTo(out: OutputStream) = exportTo { out }

    /** [open] runs inside the try: a provider that refuses the write is a failed export, not a crash. */
    suspend fun exportTo(open: () -> OutputStream?) {
        busy.value = true
        try {
            val missing = (open() ?: throw java.io.IOException("Couldn't open the file")).use { exporter.export(it) }
            status.value = if (missing == 0) "Export saved." else "Export saved. $missing ${if (missing == 1) "image wasn't" else "images weren't"} on this ${com.iambishistha.omanote.platform.forDevice("phone", "computer")}, so ${if (missing == 1) "it isn't" else "they aren't"} in it."
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            status.value = "Couldn't export. Try again."; android.util.Log.w("omanote", "Export failed", e)
        } catch (e: OutOfMemoryError) {
            status.value = "Couldn't export: not enough memory."; android.util.Log.w("omanote", "Export failed", e)
        } finally {
            busy.value = false
        }
    }

    suspend fun importFrom(input: InputStream) = importFrom { input }

    /** [open] runs inside the try: a file that can't be opened (not on the phone) is a failed import, not a crash. */
    suspend fun importFrom(open: () -> InputStream?) {
        busy.value = true
        try {
            val input = open() ?: throw java.io.IOException("Couldn't open the file")
            status.value = when (val r = input.use { importer.import(it) }) {
                is ImportResult.Done -> {
                    val parts = r.counts.filterValues { it > 0 }.entries.joinToString(", ") { (k, v) -> "$v $k" }
                    val skipped = if (r.skippedImages > 0) " ${r.skippedImages} images couldn't be read." else ""
                    val warnings = r.warnings.joinToString("") { " $it" }
                    "Imported ${parts.ifEmpty { "nothing new" }}.$skipped$warnings"
                }
                is ImportResult.Invalid -> importFailureLine(r.reason)
            }
            scope.launch {
                try { onRemindersChanged() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("omanote", "Reminders not rescheduled", e) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Not the file's fault: the import was stopped (it runs on the app's scope, so this is rare).
            throw e
        } catch (e: Exception) {
            status.value = IMPORT_FAILED; android.util.Log.w("omanote", "Import failed", e)
        } finally {
            busy.value = false
        }
    }
}

/** What a failed import says, whatever went wrong with the file. */
const val IMPORT_FAILED = "Couldn't read that file. Choose an omanote export."

/**
 * What a failed import says. Two failures a person can act on keep their reason (not enough space;
 * an export from a newer version); everything else is the plain line, with the reason in Logcat.
 */
fun importFailureLine(reason: String): String = when {
    reason.startsWith("Not enough storage") -> reason
    reason.contains("too large") -> "$reason."
    reason.startsWith("Unsupported export version") -> "This export is from a newer omanote. Update the app, then try again."
    else -> IMPORT_FAILED.also { android.util.Log.w("omanote", "Import refused: $reason") }
}
