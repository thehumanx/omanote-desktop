package com.iambishistha.omanote.desktop

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Test
import org.junit.Assert.assertEquals

class StartupCacheTest {
    private val folder = Files.createTempDirectory("omanote-app").toFile()
    private val built = 1_577_836_800L // seconds
    private val installed = 1_700_000_000L

    @After fun clear() { folder.deleteRecursively() }

    private fun file(name: String) = File(folder, name).apply { writeText(name); setLastModified(installed * 1000) }
    private fun File.date() = lastModified() / 1000

    @Test fun jarsAnInstallerRedatedGetTheirDateBack() {
        val cache = file("app.aot"); val jars = listOf(file("a.jar"), file("b.jar"))
        assertEquals(2, restoreJarDates("${jars[0]}${File.pathSeparator}${jars[1]}", "$built"))
        assertEquals(listOf(built, built), jars.map { it.date() })
        assertEquals(installed, cache.date())
        assertEquals(0, restoreJarDates("${jars[0]}${File.pathSeparator}${jars[1]}", "$built"))
    }

    @Test fun nothingChangesWithoutACache() {
        val jar = file("a.jar")
        assertEquals(0, restoreJarDates(jar.path, "$built"))
        assertEquals(installed, jar.date())
    }

    @Test fun nothingChangesInADevelopersRun() {
        file("app.aot"); val jar = file("a.jar")
        assertEquals(0, restoreJarDates(jar.path, null))
        assertEquals(installed, jar.date())
    }

    @Test fun aJarOutsideTheAppIsLeftAlone() {
        file("app.aot"); val jar = file("a.jar")
        val elsewhere = Files.createTempFile("other", ".jar").toFile().apply { setLastModified(installed * 1000) }
        restoreJarDates("$jar${File.pathSeparator}$elsewhere", "$built")
        assertEquals(installed, elsewhere.date())
        elsewhere.delete()
    }
}
