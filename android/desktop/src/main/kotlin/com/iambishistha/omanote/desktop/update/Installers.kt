package com.iambishistha.omanote.desktop.update

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** What installing an update led to. */
enum class InstallOutcome {
    /** The new version is in place (or its installer is running): omanote should close now. */
    Restarting,
    /** The system's own installer opened; the person finishes there. */
    OpenedInstaller,
    /** omanote couldn't replace itself; the downloaded installer is open for the person to use. */
    NeedsManualStep,
}

/** What installing led to, and what to start once this copy of omanote has fully shut down. */
data class InstallResult(val outcome: InstallOutcome, val relaunch: List<String>? = null)

/** Puts a verified download in place. Nothing here starts a second omanote while this one runs. */
fun interface Installer {
    fun install(file: File): InstallResult
}

/** Starts [command] detached from omanote, so it keeps running after omanote closes. */
fun launchDetached(command: List<String>) {
    ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
}

/** Runs [command] and waits; its exit code (-1 when it couldn't start). */
fun runAndWait(command: List<String>): Int = runCatching { ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() }.getOrDefault(-1)

/** The installer for this copy of omanote, by its [platform] key (see platformKey). */
fun installerFor(
    platform: String,
    appImagePath: String?,
    appBundle: File?,
    launch: (List<String>) -> Unit = ::launchDetached,
    windowsExe: String? = null,
): Installer = when (platform) {
    "windows-x64" -> WindowsMsiInstaller(launch, windowsExe)
    "macos-arm64", "macos-x64" -> MacDmgInstaller(appBundle, launch, ::runAndWait)
    "linux-appimage" -> AppImageInstaller(appImagePath ?: error("no AppImage path"))
    else -> DebInstaller(launch)
}

/**
 * Windows: the per-user .msi shares the installed one's upgrade code, so it replaces it in place.
 * One detached `cmd` waits for the installer (which needs omanote closed, so it starts as omanote
 * exits), then opens the new [exe].
 */
class WindowsMsiInstaller(private val launch: (List<String>) -> Unit, private val exe: String? = null) : Installer {
    override fun install(file: File): InstallResult {
        val reopen = exe?.let { " & start \"\" \"$it\"" } ?: ""
        launch(listOf("cmd", "/c", "start \"\" /wait msiexec /i \"${file.absolutePath}\" /passive$reopen"))
        return InstallResult(InstallOutcome.Restarting)
    }
}

/**
 * macOS: mounts the .dmg, copies its omanote.app beside the running one, then swaps the two (the
 * old bundle is replaced whole, never merged into), and reopens it once this copy has shut down.
 * When the app's folder isn't writable (it's running from the disk image, say) or a step fails,
 * the running app is left as it was and the .dmg opens for the person to drag across.
 */
class MacDmgInstaller(private val appBundle: File?, private val launch: (List<String>) -> Unit, private val run: (List<String>) -> Int) : Installer {
    override fun install(file: File): InstallResult {
        val bundle = appBundle
        if (bundle == null || !bundle.parentFile.canWrite()) return manual(file)
        val next = File(bundle.parentFile, "${bundle.name}.new").also { it.deleteRecursively() }
        val old = File(bundle.parentFile, "${bundle.name}.old").also { it.deleteRecursively() }
        val mount = Files.createTempDirectory("omanote-update").toFile()
        val attached = run(listOf("hdiutil", "attach", "-nobrowse", "-quiet", "-mountpoint", mount.absolutePath, file.absolutePath)) == 0
        val copied = attached && run(listOf("ditto", File(mount, "omanote.app").absolutePath, next.absolutePath)) == 0
        if (attached) run(listOf("hdiutil", "detach", "-quiet", mount.absolutePath))
        if (!copied || !next.isDirectory) {
            next.deleteRecursively()
            return manual(file)
        }
        if (!bundle.renameTo(old)) {
            next.deleteRecursively()
            return manual(file)
        }
        if (!next.renameTo(bundle)) {
            old.renameTo(bundle)
            next.deleteRecursively()
            return manual(file)
        }
        old.deleteRecursively()
        return InstallResult(InstallOutcome.Restarting, relaunch = listOf("open", "-n", bundle.absolutePath))
    }

    private fun manual(file: File): InstallResult {
        launch(listOf("open", file.absolutePath))
        return InstallResult(InstallOutcome.NeedsManualStep)
    }
}

/** Linux AppImage: the new file replaces the running one at the same path, so menu entries stay right. */
class AppImageInstaller(private val appImagePath: String) : Installer {
    override fun install(file: File): InstallResult {
        val target = File(appImagePath)
        val next = File("$appImagePath.new")
        file.copyTo(next, overwrite = true)
        next.setExecutable(true, false)
        Files.move(next.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return InstallResult(InstallOutcome.Restarting, relaunch = listOf(target.absolutePath))
    }
}

/** Linux .deb: installing needs root, so it opens in the system's software installer. */
class DebInstaller(private val launch: (List<String>) -> Unit) : Installer {
    override fun install(file: File): InstallResult {
        launch(listOf("xdg-open", file.absolutePath))
        return InstallResult(InstallOutcome.OpenedInstaller)
    }
}

/** The app-menu entry for an AppImage at [appImagePath]; its window class matches WindowClass.kt. */
fun desktopEntry(appImagePath: String): String = """
    [Desktop Entry]
    Type=Application
    Name=omanote
    Comment=A canvas for your thoughts
    Exec="$appImagePath"
    Icon=omanote
    Terminal=false
    Categories=Office;
    StartupWMClass=omanote
""".trimIndent() + "\n"

/** Writes the menu entry and its icon under [home]'s ~/.local/share. */
fun writeMenuEntry(home: File, appImagePath: String, icon: ByteArray?) {
    File(home, ".local/share/applications/omanote.desktop").apply { parentFile.mkdirs(); writeText(desktopEntry(appImagePath)) }
    if (icon != null) File(home, ".local/share/icons/hicolor/256x256/apps/omanote.png").apply { parentFile.mkdirs(); writeBytes(icon) }
}
