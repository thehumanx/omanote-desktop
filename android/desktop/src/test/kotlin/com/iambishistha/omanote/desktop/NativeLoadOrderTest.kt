package com.iambishistha.omanote.desktop

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * main() loads Skia, and with it the system's C++ library, before anything opens the database
 * (NativeLoadOrder.kt). The other order crashes the packaged app on Linux systems with a newer
 * libstdc++, and only there, so this guards the order itself.
 */
class NativeLoadOrderTest {
    @Test fun graphicsLoadBeforeTheDatabase() {
        val main = File("src/main/kotlin/com/iambishistha/omanote/desktop/Main.kt").readText()
        val body = main.substringAfter("fun main(args: Array<String>) {")
        val load = body.indexOf("loadGraphicsBeforeDatabase()")
        val firstDb = listOf("desktopGraph(", "defaultDataDir()", "RemoteImageCache(").map { body.indexOf(it) }.filter { it >= 0 }.min()
        assertTrue("main() must call loadGraphicsBeforeDatabase() before it touches the data folder", load in 0 until firstDb)
    }
}
