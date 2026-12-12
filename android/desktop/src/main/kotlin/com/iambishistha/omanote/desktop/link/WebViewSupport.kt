package com.iambishistha.omanote.desktop.link

import java.io.File

private const val WEBKIT_LIB = "libwebkit2gtk-4.1.so.0"

/**
 * Whether the system can draw a web page in omanote. macOS (WKWebView) and Windows (WebView2)
 * always can; Linux needs WebKitGTK 4.1, found in a library folder or in ldconfig's cache. Without
 * it, Nucleus's web view stays blank, so links go to the browser instead.
 */
fun webViewAvailable(os: String, libDirs: List<File>, ldconfig: () -> String?): Boolean {
    if (!os.startsWith("Linux", ignoreCase = true)) return true
    if (libDirs.any { File(it, WEBKIT_LIB).exists() }) return true
    return ldconfig()?.contains(WEBKIT_LIB) == true
}

/** [webViewAvailable] for this machine, checked once. */
val systemWebViewAvailable: Boolean by lazy {
    webViewAvailable(
        System.getProperty("os.name").orEmpty(),
        listOf("/usr/lib", "/usr/lib64", "/usr/lib/x86_64-linux-gnu", "/usr/lib/aarch64-linux-gnu").map(::File),
    ) {
        runCatching {
            val p = ProcessBuilder("/sbin/ldconfig", "-p").redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readText().also { p.waitFor() }
        }.getOrNull()
    }
}
