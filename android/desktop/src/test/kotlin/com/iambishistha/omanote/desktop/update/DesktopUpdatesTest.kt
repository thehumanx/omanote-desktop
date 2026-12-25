package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.ui.update.Release
import com.iambishistha.omanote.ui.update.ReleaseAsset
import com.iambishistha.omanote.ui.update.UpdateState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopUpdatesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun installWaitsUntilSyncIsIdle() = runTest(StandardTestDispatcher()) {
        val busy = MutableStateFlow(true)
        val installed = mutableListOf<File>()
        val release = Release("1.0.1", "notes", mapOf("linux-appimage" to ReleaseAsset("https://x/f", 1, "00")))
        val updates = DesktopUpdates(
            check = { UpdateState.Available(release, release.assets.getValue("linux-appimage")) },
            download = { _, _ -> tmp.newFile("f") },
            installer = Installer { installed += it; InstallResult(InstallOutcome.OpenedInstaller) },
            verify = { _, _ -> true },
            syncBusy = busy,
            scope = this as TestScope,
            exit = {},
        )
        updates.checkNow()
        advanceUntilIdle()
        assertTrue(updates.state.value is UpdateState.Available)
        updates.install()
        advanceUntilIdle()
        assertEquals(0, installed.size)
        busy.value = false
        advanceUntilIdle()
        assertEquals(1, installed.size)
    }

    private fun updates(scope: TestScope, downloads: MutableList<Int>, verify: (File, ReleaseAsset) -> Boolean, installed: MutableList<File>, exits: MutableList<List<String>?>, unsaved: suspend () -> String? = { null }): DesktopUpdates {
        val release = Release("1.0.1", "notes", mapOf("linux-appimage" to ReleaseAsset("https://x/f", 1, "00")))
        return DesktopUpdates(
            check = { UpdateState.Available(release, release.assets.getValue("linux-appimage")) },
            download = { _, _ -> downloads += 1; tmp.newFile("f${downloads.size}") },
            installer = Installer { installed += it; InstallResult(InstallOutcome.Restarting, relaunch = listOf("/x/omanote.AppImage")) },
            verify = verify,
            syncBusy = MutableStateFlow(false),
            scope = scope,
            exit = { exits += it },
            unsaved = unsaved,
        )
    }

    @Test fun anUpdateWaitsForTextThatCantBeSaved() = runTest(StandardTestDispatcher()) {
        val installed = mutableListOf<File>()
        val exits = mutableListOf<List<String>?>()
        var why: String? = "This note is too long to save."
        val u = updates(this as TestScope, mutableListOf(), { _, _ -> true }, installed, exits) { why }
        u.checkNow(); advanceUntilIdle()
        u.install(); advanceUntilIdle()
        assertEquals(UpdateState.Failed("This note is too long to save. Then update again."), u.state.value)
        assertEquals(0, installed.size + exits.size)
        why = null
        u.checkNow(); advanceUntilIdle()
        u.install(); advanceUntilIdle()
        assertEquals(1, exits.size)
    }

    @Test fun aDoubleClickDownloadsOnce() = runTest(StandardTestDispatcher()) {
        val downloads = mutableListOf<Int>()
        val u = updates(this as TestScope, downloads, { _, _ -> true }, mutableListOf(), mutableListOf())
        u.checkNow(); advanceUntilIdle()
        u.install(); u.install()
        advanceUntilIdle()
        assertEquals(1, downloads.size)
    }

    @Test fun aFileChangedAfterDownloadIsNotInstalled() = runTest(StandardTestDispatcher()) {
        val installed = mutableListOf<File>()
        val u = updates(this as TestScope, mutableListOf(), { _, _ -> false }, installed, mutableListOf())
        u.checkNow(); advanceUntilIdle()
        u.install(); advanceUntilIdle()
        assertEquals(0, installed.size)
        assertTrue(u.state.value is UpdateState.Failed)
    }

    @Test fun theRelaunchWaitsForExit() = runTest(StandardTestDispatcher()) {
        val exits = mutableListOf<List<String>?>()
        val u = updates(this as TestScope, mutableListOf(), { _, _ -> true }, mutableListOf(), exits)
        u.checkNow(); advanceUntilIdle()
        u.install(); advanceUntilIdle()
        assertEquals(listOf(listOf("/x/omanote.AppImage")), exits)
    }

    @Test fun downloadsGoToAFolderOnlyThisUserCanOpen() {
        val dir = privateDownloadDir()
        assertTrue(dir.isDirectory)
        if (!System.getProperty("os.name").startsWith("Windows")) {
            val perms = java.nio.file.Files.getPosixFilePermissions(dir.toPath()).map { it.name }.toSet()
            assertEquals(setOf("OWNER_READ", "OWNER_WRITE", "OWNER_EXECUTE"), perms)
        }
    }
}
