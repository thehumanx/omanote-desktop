package com.iambishistha.omanote.desktop.update

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstallersTest {
    @get:Rule val tmp = TemporaryFolder()
    private val launched = mutableListOf<List<String>>()
    private val launch: (List<String>) -> Unit = { launched += it }

    @Test fun eachPlatformGetsItsInstaller() {
        assertTrue(installerFor("windows-x64", null, null, launch) is WindowsMsiInstaller)
        assertTrue(installerFor("macos-arm64", null, null, launch) is MacDmgInstaller)
        assertTrue(installerFor("linux-appimage", "/x/omanote.AppImage", null, launch) is AppImageInstaller)
        assertTrue(installerFor("windows-x64", null, null, launch, windowsExe = "C:\\omanote.exe") is WindowsMsiInstaller)
        assertTrue(installerFor("linux-deb", null, null, launch) is DebInstaller)
    }

    @Test fun windowsRunsTheMsiThenReopensOmanote() {
        val msi = tmp.newFile("omanote-windows-x64.msi")
        val result = WindowsMsiInstaller(launch, "C:\\Users\\sam\\AppData\\Local\\omanote\\omanote.exe").install(msi)
        assertEquals(InstallOutcome.Restarting, result.outcome)
        val command = launched.single().joinToString(" ")
        assertTrue(command, command.contains("msiexec /i \"${msi.absolutePath}\" /passive"))
        assertTrue(command, command.contains("omanote.exe"))
    }

    @Test fun theAppImageIsReplacedInPlaceAndRelaunched() {
        val current = tmp.newFile("omanote.AppImage").apply { writeBytes(byteArrayOf(1, 1, 1)) }
        val update = tmp.newFile("download.AppImage").apply { writeBytes(byteArrayOf(2, 2, 2, 2)) }
        val result = AppImageInstaller(current.absolutePath).install(update)
        assertEquals(InstallOutcome.Restarting, result.outcome)
        assertArrayEquals(byteArrayOf(2, 2, 2, 2), current.readBytes())
        assertTrue(current.canExecute())
        assertFalse(File(current.absolutePath + ".new").exists())
        // Relaunched only after this copy has shut down, never alongside it.
        assertEquals(listOf(current.absolutePath), result.relaunch)
        assertTrue(launched.isEmpty())
    }

    @Test fun aMacAppItCantWriteNeedsTheUser() {
        val dmg = tmp.newFile("omanote-macos-arm64.dmg")
        val bundle = tmp.newFolder("ro", "omanote.app")
        bundle.parentFile.setWritable(false)
        try {
            assertEquals(InstallOutcome.NeedsManualStep, MacDmgInstaller(bundle, launch) { 0 }.install(dmg).outcome)
            assertEquals(listOf("open", dmg.absolutePath), launched.single())
        } finally {
            bundle.parentFile.setWritable(true)
        }
    }

    @Test fun aMacUpdateReplacesTheWholeBundle() {
        val dmg = tmp.newFile("omanote-macos-arm64.dmg")
        val bundle = tmp.newFolder("Applications", "omanote.app")
        File(bundle, "Contents/app/old-only.jar").apply { parentFile.mkdirs(); writeText("old") }
        File(bundle, "Contents/app/omanote.jar").writeText("old")
        // Stands in for hdiutil and ditto: attach puts the new app at the mount point; ditto copies.
        val run: (List<String>) -> Int = { cmd ->
            when (cmd[0]) {
                "hdiutil" -> {
                    if (cmd[1] == "attach") File(cmd[cmd.indexOf("-mountpoint") + 1], "omanote.app/Contents/app/omanote.jar").apply { parentFile.mkdirs(); writeText("new") }
                    0
                }
                "ditto" -> { File(cmd[1]).copyRecursively(File(cmd[2]), overwrite = true); 0 }
                else -> 1
            }
        }
        val result = MacDmgInstaller(bundle, launch, run).install(dmg)
        assertEquals(InstallOutcome.Restarting, result.outcome)
        assertEquals("new", File(bundle, "Contents/app/omanote.jar").readText())
        assertFalse(File(bundle, "Contents/app/old-only.jar").exists())
        assertFalse(File(bundle.parentFile, "omanote.app.new").exists())
        assertFalse(File(bundle.parentFile, "omanote.app.old").exists())
        assertEquals(listOf("open", "-n", bundle.absolutePath), result.relaunch)
    }

    @Test fun theDebOpensInTheSystemInstaller() {
        val deb = tmp.newFile("omanote-linux-amd64.deb")
        assertEquals(InstallOutcome.OpenedInstaller, DebInstaller(launch).install(deb).outcome)
        assertEquals(listOf("xdg-open", deb.absolutePath), launched.single())
    }

    @Test fun theMenuEntryPointsAtTheAppImage() {
        val entry = desktopEntry("/home/sam/Apps/omanote.AppImage")
        assertTrue(entry.lines().contains("Exec=\"/home/sam/Apps/omanote.AppImage\""))
        assertTrue(entry.lines().contains("StartupWMClass=omanote"))
        val home = tmp.newFolder("home")
        writeMenuEntry(home, "/home/sam/Apps/omanote.AppImage", byteArrayOf(9))
        assertEquals(entry, File(home, ".local/share/applications/omanote.desktop").readText())
        assertTrue(File(home, ".local/share/icons/hicolor/256x256/apps/omanote.png").exists())
    }
}
