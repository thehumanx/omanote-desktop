package com.iambishistha.omanote.desktop.inbox

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BrowserSignUpTest {
    @get:Rule val tmp = TemporaryFolder()
    private val home get() = tmp.root
    private val program = File("/opt/omanote/bin/omanote")
    private val commands = mutableListOf<List<String>>()
    private fun signUp(os: String = "Linux", program: File = this.program, env: Map<String, String> = emptyMap()) =
        signUpWithBrowsers(program, os, home, env, File(home, "data")) { commands += it }

    private fun has(vararg folders: String) = folders.forEach { File(home, it).mkdirs() }
    private fun json(path: String) = Json.parseToJsonElement(File(home, path).readText()).jsonObject
    private val name = "com.omanote.save.json"

    @Test fun onlyBrowsersThatAreThere() {
        has(".config/vivaldi", ".config/BraveSoftware/Brave-Browser")
        signUp()
        val written = home.walkTopDown().filter { it.name == name }.map { it.relativeTo(home).path }.toSet()
        assertEquals(setOf(".config/vivaldi/NativeMessagingHosts/$name", ".config/BraveSoftware/Brave-Browser/NativeMessagingHosts/$name"), written)
    }

    @Test fun chromeAndFirefoxGetTheirOwnKindOfFile() {
        has(".config/google-chrome", ".mozilla/firefox")
        signUp()
        val chrome = json(".config/google-chrome/NativeMessagingHosts/$name")
        assertEquals("com.omanote.save", chrome["name"]!!.jsonPrimitive.content)
        assertEquals("stdio", chrome["type"]!!.jsonPrimitive.content)
        assertEquals(program.path, chrome["path"]!!.jsonPrimitive.content)
        assertEquals("chrome-extension://foafmfgfdbdiiggmmfdoalgpfhkejbjn/", chrome["allowed_origins"]!!.jsonArray.single().jsonPrimitive.content)
        assertFalse("allowed_extensions" in chrome)
        val firefox = json(".mozilla/native-messaging-hosts/$name")
        assertEquals("omanote@iambishistha.com", firefox["allowed_extensions"]!!.jsonArray.single().jsonPrimitive.content)
        assertFalse("allowed_origins" in firefox)
    }

    /** Zen, LibreWolf and Firefox itself all read ~/.mozilla (checked in Zen 1.27, 2026-12-24). */
    @Test fun zenReadsFirefoxsFolder() {
        has(".config/zen")
        signUp()
        assertTrue(File(home, ".mozilla/native-messaging-hosts/$name").isFile)
    }

    @Test fun aMacsPlaces() {
        has("Library/Application Support/Google/Chrome", "Library/Application Support/Firefox")
        signUp(os = "Mac OS X")
        assertTrue(File(home, "Library/Application Support/Google/Chrome/NativeMessagingHosts/$name").isFile)
        assertTrue(File(home, "Library/Application Support/Mozilla/NativeMessagingHosts/$name").isFile)
    }

    @Test fun windowsWritesTheKeys() {
        has("Local/Google/Chrome", "Roaming/Mozilla")
        signUp(os = "Windows 11", program = File("C:\\omanote\\omanote.exe"), env = mapOf("LOCALAPPDATA" to "$home/Local", "APPDATA" to "$home/Roaming"))
        val data = File(home, "data/browsers")
        assertEquals(
            listOf(
                listOf("reg", "add", "HKCU\\Software\\Google\\Chrome\\NativeMessagingHosts\\com.omanote.save", "/ve", "/t", "REG_SZ", "/d", File(data, "chrome.json").path, "/f"),
                listOf("reg", "add", "HKCU\\Software\\Mozilla\\NativeMessagingHosts\\com.omanote.save", "/ve", "/t", "REG_SZ", "/d", File(data, "firefox.json").path, "/f"),
            ),
            commands,
        )
        assertEquals("C:\\omanote\\omanote.exe", json("data/browsers/chrome.json")["path"]!!.jsonPrimitive.content)
    }

    @Test fun anUnchangedFileIsLeftAloneAndAMovedProgramIsCorrected() {
        has(".config/chromium")
        signUp()
        val file = File(home, ".config/chromium/NativeMessagingHosts/$name").apply { setLastModified(1_000_000) }
        signUp()
        assertEquals(1_000_000, file.lastModified())
        signUp(program = File("/new/omanote"))
        assertTrue("/new/omanote" in file.readText())
    }

    @Test fun oneBrowserThatRefusesDoesntStopTheNext() {
        has(".config/google-chrome", ".config/vivaldi")
        File(home, ".config/google-chrome/NativeMessagingHosts").writeText("in the way")
        signUp()
        assertTrue(File(home, ".config/vivaldi/NativeMessagingHosts/$name").isFile)
    }

    // ---- Which omanote may sign up

    private fun installed(env: Map<String, String> = emptyMap(), appPath: String? = "/opt/omanote/bin/omanote", os: String = "Linux") = installedProgram(os, env, appPath, "/home/sam")?.path

    @Test fun theInstalledProgram() = assertEquals("/opt/omanote/bin/omanote", installed())
    @Test fun anAppImageSignsUpItsOwnFile() = assertEquals("/home/sam/omanote.AppImage", installed(mapOf("APPIMAGE" to "/home/sam/omanote.AppImage"), "/tmp/.mount_x/bin/omanote"))
    @Test fun aGradleRunSignsUpNothing() = assertNull(installed(appPath = null))
    @Test fun aMacOpenedFromTheDownloadSignsUpNothing() = assertNull(installed(appPath = "/private/var/folders/x/AppTranslocation/1/d/omanote.app/Contents/MacOS/omanote", os = "Mac OS X"))
    @Test fun aCopyOnAnotherDataFolderSignsUpNothing() {
        assertNull(installed(mapOf("XDG_DATA_HOME" to "/tmp/test")))
        assertEquals("/opt/omanote/bin/omanote", installed(mapOf("XDG_DATA_HOME" to "/home/sam/.local/share")))
    }
}
