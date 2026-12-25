package com.iambishistha.omanote.desktop

import java.io.File

/**
 * Puts back the date the build gave the app's jars, for the next start. Java uses the start-up cache beside
 * them (app.aot) only while they have it, and the Windows and Mac installers give files new dates. [date]
 * is in seconds, from `omanote.jarDate` in build.gradle.kts, and missing outside a packaged app. Stops at
 * the first jar that can't be changed (an install someone else owns). Returns how many it changed.
 */
fun restoreJarDates(classPath: String, date: String?): Int {
    val seconds = date?.toLongOrNull() ?: return 0
    val jars = classPath.split(File.pathSeparator).map(::File).filter { it.name.endsWith(".jar") }
    val folder = jars.firstOrNull()?.parentFile ?: return 0
    if (!File(folder, "app.aot").isFile) return 0
    return jars.filter { it.parentFile == folder && it.lastModified() / 1000 != seconds }
        .takeWhile { it.setLastModified(seconds * 1000) }.count()
}

fun restoreJarDates() {
    runCatching { restoreJarDates(System.getProperty("java.class.path").orEmpty(), System.getProperty("omanote.jarDate")) }
}
