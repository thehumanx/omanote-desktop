package com.iambishistha.omanote.desktop.link

import java.io.File

/** What to say when a page's video can't play here, and the command that fixes it, where there's one for this system. */
data class VideoHelp(val message: String, val command: String?)

/**
 * On Linux the web view plays video with the system's GStreamer plugins, which omanote can't install
 * itself. [osRelease] is /etc/os-release, which names the distribution and the ones it's based on.
 */
fun videoHelp(
    os: String = System.getProperty("os.name").orEmpty(),
    osRelease: String = runCatching { File("/etc/os-release").readText() }.getOrDefault(""),
): VideoHelp {
    if (!os.startsWith("Linux", ignoreCase = true)) return VideoHelp("This computer can't play this video here.", null)
    val values = osRelease.lines().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().trim('"', '\'') }
    val family = (listOfNotNull(values["ID"]) + values["ID_LIKE"].orEmpty().split(' ')).map { it.lowercase() }
    val command = when {
        "arch" in family -> "sudo pacman -S --needed gst-libav gst-plugins-good gst-plugins-bad"
        "debian" in family || "ubuntu" in family -> "sudo apt install gstreamer1.0-libav gstreamer1.0-plugins-good gstreamer1.0-plugins-bad"
        else -> null
    }
    return VideoHelp(
        if (command != null) "Videos here need GStreamer's plugins. Install them, then restart omanote."
        else "Videos here need GStreamer's plugins (libav, good and bad). Install them, then restart omanote.",
        command,
    )
}
