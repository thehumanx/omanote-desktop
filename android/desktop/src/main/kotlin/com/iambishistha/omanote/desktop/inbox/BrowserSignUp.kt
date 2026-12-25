package com.iambishistha.omanote.desktop.inbox

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import java.io.File
import java.util.concurrent.TimeUnit

private const val HOST = "com.omanote.save"

/** A browser on this computer: [found] exists when it's here; its list of helpers is [hosts], or on Windows [key]. */
private class Browser(val firefox: Boolean, val found: List<File>, val hosts: File?, val key: String?)

private fun browsers(os: String, home: File, env: Map<String, String>): List<Browser> {
    fun chromes(base: File, names: List<Pair<String, String>>, key: Boolean) = names.map { (folder, registry) ->
        Browser(false, listOf(File(base, folder)), File(base, "$folder/NativeMessagingHosts").takeIf { !key }, "HKCU\\Software\\$registry\\NativeMessagingHosts\\$HOST".takeIf { key })
    }
    return when {
        os.startsWith("Windows", ignoreCase = true) -> {
            val local = File(env["LOCALAPPDATA"] ?: "$home/AppData/Local")
            val roaming = File(env["APPDATA"] ?: "$home/AppData/Roaming")
            chromes(local, listOf("Google/Chrome" to "Google\\Chrome", "Chromium" to "Chromium", "Microsoft/Edge" to "Microsoft\\Edge", "BraveSoftware/Brave-Browser" to "BraveSoftware\\Brave-Browser", "Vivaldi" to "Vivaldi"), key = true) +
                Browser(true, listOf(File(roaming, "Mozilla"), File(roaming, "zen"), File(roaming, "librewolf")), null, "HKCU\\Software\\Mozilla\\NativeMessagingHosts\\$HOST")
        }
        os.startsWith("Mac", ignoreCase = true) -> {
            val base = File(home, "Library/Application Support")
            chromes(base, listOf("Google/Chrome", "Chromium", "Microsoft Edge", "BraveSoftware/Brave-Browser", "Vivaldi").map { it to "" }, key = false) +
                Browser(true, listOf("Firefox", "zen", "LibreWolf").map { File(base, it) }, File(base, "Mozilla/NativeMessagingHosts"), null)
        }
        else -> {
            val base = File(env["XDG_CONFIG_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.config")
            chromes(base, listOf("google-chrome", "chromium", "microsoft-edge", "BraveSoftware/Brave-Browser", "vivaldi").map { it to "" }, key = false) +
                // Firefox and what's made from it all read ~/.mozilla for this, wherever their profiles are.
                Browser(true, listOf(".mozilla", ".zen", ".librewolf", "snap/firefox").map { File(home, it) } + listOf("mozilla", "zen", "librewolf").map { File(base, it) }, File(home, ".mozilla/native-messaging-hosts"), null)
        }
    }
}

/**
 * The program browsers should start, or null when this copy mustn't be it: run from the source, opened
 * by macOS from a temporary place, or a test copy keeping its data elsewhere (a browser would start it
 * without that setting, and the saves would land in the real omanote).
 */
fun installedProgram(os: String, env: Map<String, String>, appPath: String?, home: String): File? {
    val elsewhere = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }?.let { File(it) != File(home, ".local/share") } == true
    val program = env["APPIMAGE"]?.takeIf { it.isNotBlank() } ?: appPath ?: return null
    if ("/AppTranslocation/" in program) return null
    if (elsewhere && !os.startsWith("Windows", ignoreCase = true) && !os.startsWith("Mac", ignoreCase = true)) return null
    return File(program)
}

/**
 * Tells each browser on this computer, for this user only, that omanote's extension may start
 * [program] (spec 2026-12-24-extension-to-app). Done at every start, so an update or a move corrects it.
 */
fun signUpWithBrowsers(program: File, os: String, home: File, env: Map<String, String>, dataDir: File, run: (List<String>) -> Unit = ::runQuietly) {
    for (b in browsers(os, home, env)) runCatching {
        if (b.found.none { it.isDirectory }) return@runCatching
        val file = b.hosts?.let { File(it, "$HOST.json") } ?: File(dataDir, if (b.firefox) "browsers/firefox.json" else "browsers/chrome.json")
        val text = buildJsonObject {
            put("name", HOST)
            put("description", "Takes what you save in the browser to omanote")
            put("path", program.path)
            put("type", "stdio")
            if (b.firefox) putJsonArray("allowed_extensions") { add(FIREFOX_EXTENSION) }
            else putJsonArray("allowed_origins") { add("chrome-extension://$CHROME_EXTENSION/") }
        }.toString()
        if (!file.isFile || file.readText() != text) { file.parentFile.mkdirs(); file.writeText(text) }
        b.key?.let { run(listOf("reg", "add", it, "/ve", "/t", "REG_SZ", "/d", file.path, "/f")) }
    }
}

private fun runQuietly(command: List<String>) {
    ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor(10, TimeUnit.SECONDS)
}

/** Signs this copy up, off the window's thread, when it's the installed one. */
fun signUpInstalledOmanote(dataDir: File) {
    val os = System.getProperty("os.name").orEmpty()
    val home = System.getProperty("user.home").orEmpty()
    val program = installedProgram(os, System.getenv(), System.getProperty("jpackage.app-path"), home) ?: return
    Thread({ signUpWithBrowsers(program, os, File(home), System.getenv(), dataDir) }, "browser-sign-up").apply { isDaemon = true; start() }
}
