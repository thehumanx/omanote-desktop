package com.iambishistha.omanote.desktop.link

/** Where a link the user clicks opens: in the panel beside omanote, or with the system (the browser, the mail app). */
enum class LinkTarget { PANEL, SYSTEM }

/**
 * Web links open in the panel when the setting is on and the system has a web view; everything
 * else (mail, phone, files, a link that doesn't parse) goes to the system as before.
 */
fun linkTarget(uri: String, openInApp: Boolean, webViewAvailable: Boolean): LinkTarget {
    if (!openInApp || !webViewAvailable) return LinkTarget.SYSTEM
    val scheme = runCatching { java.net.URI(uri.trim()).scheme }.getOrNull()?.lowercase()
    return if (scheme == "http" || scheme == "https") LinkTarget.PANEL else LinkTarget.SYSTEM
}
