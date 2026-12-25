package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.ui.update.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import okhttp3.OkHttpClient
import java.io.File
import java.util.Base64

/** The public half of the release signing key (scripts/desktop-release/make-update-key.mjs); empty means no updates. */
private fun updatePublicKey(): ByteArray? = runCatching {
    val text = DesktopUpdates::class.java.getResource("/update-public-key.txt")?.readText()?.trim().orEmpty()
    text.takeIf { it.isNotEmpty() }?.let { Base64.getDecoder().decode(it) }?.takeIf { it.size == 32 }
}.getOrNull()

/** The running omanote.app on a Mac (jpackage's launcher sits at omanote.app/Contents/MacOS/omanote). */
private fun macBundle(): File? = System.getProperty("jpackage.app-path")?.let { File(it).parentFile?.parentFile?.parentFile }?.takeIf { it.name.endsWith(".app") }

/** This copy of omanote's updates, wired to the graph's sync (installs wait for it) and settings. */
fun desktopUpdates(graph: AppGraph, scope: CoroutineScope, exit: (relaunch: List<String>?) -> Unit): DesktopUpdates {
    val os = System.getProperty("os.name").orEmpty()
    val appImage = System.getenv("APPIMAGE")?.takeIf { it.isNotBlank() }
    val platform = platformKey(os, System.getProperty("os.arch").orEmpty(), appImage)
    // Built on first use, on the updates' own thread: making the client loads the system's
    // trusted certificates, which cost about 150 ms of the launch on the UI thread.
    val http by lazy { OkHttpClient() }
    val key = updatePublicKey()
    val checker by lazy { key?.let { UpdateChecker(http, UpdateChecker.RELEASES_BASE, it, graph.platform.version, platform) } }
    val prefs = graph.platform.preferences("updates")
    val home = File(System.getProperty("user.home").orEmpty())
    return DesktopUpdates(
        check = { checker?.check() ?: UpdateState.Idle },
        download = { asset, progress -> downloadVerified(http, asset, privateDownloadDir(), progress) },
        installer = installerFor(platform, appImage, macBundle(), windowsExe = System.getProperty("jpackage.app-path")),
        syncBusy = graph.sync.status.map { it is SyncStatus.Syncing }.stateIn(scope, SharingStarted.Eagerly, false),
        scope = scope,
        exit = exit,
        unsaved = graph::saveOpenEditors,
        version = graph.platform.version,
        initialAutoCheck = prefs.getBoolean("autoCheck", true),
        saveAutoCheck = { prefs.edit().putBoolean("autoCheck", it).apply() },
        menuEntry = appImage?.let { path -> { writeMenuEntry(home, path, DesktopUpdates::class.java.getResource("/omanote-icon.png")?.readBytes()) } },
        menuEntryMissing = appImage != null && !File(home, ".local/share/applications/omanote.desktop").exists(),
    )
}
