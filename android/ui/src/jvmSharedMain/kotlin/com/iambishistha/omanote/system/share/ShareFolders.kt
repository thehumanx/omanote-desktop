package com.iambishistha.omanote.system.share

import com.iambishistha.omanote.domain.normalizeLinkUrl

/** What a share becomes. */
sealed interface SharedItem {
    data class Link(val url: String) : SharedItem
    data class Text(val body: String) : SharedItem
}

/**
 * A text that is exactly one link becomes a bookmark, whatever its subject (YouTube sends the video's
 * title as one; the bookmark gets its own title from the link's preview). A link inside other words
 * becomes a bookmark too when it's from one of [SHARE_APPS] and the only link there (TikTok's "Check
 * out this video… https://vt.tiktok.com/…"); anything else becomes a note, the subject first. Blank
 * shares save nothing.
 */
fun classifyShare(text: String?, subject: String?): SharedItem? {
    val body = text?.trim().orEmpty()
    val title = subject?.trim().orEmpty()
    if (body.isEmpty() && title.isEmpty()) return null
    if (body.isNotEmpty() && body.none { it.isWhitespace() } && (body.startsWith("http://") || body.startsWith("https://") || '.' in body)) {
        normalizeLinkUrl(body)?.let { return SharedItem.Link(it) }
    }
    val links = body.split(Regex("\\s+")).filter { it.startsWith("http://") || it.startsWith("https://") }
    links.singleOrNull()?.let(::normalizeLinkUrl)?.takeIf { shareFolderFor(it) != SHARE_FALLBACK_FOLDER }?.let { return SharedItem.Link(it) }
    return SharedItem.Text(listOf(title, body).filter { it.isNotEmpty() }.joinToString("\n\n"))
}

/** Whether [name] is a folder shared links are filed into: one of [SHARE_APPS], or [SHARE_FALLBACK_FOLDER]. */
fun isShareFolder(name: String): Boolean =
    name.equals(SHARE_FALLBACK_FOLDER, ignoreCase = true) || SHARE_APPS.any { it.first.equals(name, ignoreCase = true) }

/** Where a shared link is filed when its app isn't one of [SHARE_APPS]. */
const val SHARE_FALLBACK_FOLDER = "Saved"

/** The apps people share from most, by the hosts their links use; each gets a bookmark folder of its own. */
private val SHARE_APPS = listOf(
    "Instagram" to listOf("instagram.com", "instagr.am"),
    "X" to listOf("x.com", "twitter.com", "t.co"),
    "Threads" to listOf("threads.net", "threads.com"),
    "YouTube" to listOf("youtube.com", "youtu.be"),
    "TikTok" to listOf("tiktok.com"),
    "Reddit" to listOf("reddit.com", "redd.it"),
    "Facebook" to listOf("facebook.com", "fb.com", "fb.watch"),
    "LinkedIn" to listOf("linkedin.com", "lnkd.in"),
    "Pinterest" to listOf("pinterest.com", "pin.it"),
    "Spotify" to listOf("spotify.com", "spotify.link"),
    "Medium" to listOf("medium.com"),
    "Substack" to listOf("substack.com"),
    "GitHub" to listOf("github.com"),
)

/**
 * The bookmark folder a shared link goes into: its app's (instagram.com and its subdomains →
 * "Instagram"), else [SHARE_FALLBACK_FOLDER]. Found by name, so a folder the user already has with
 * that name is reused, whatever its case.
 */
fun shareFolderFor(url: String): String {
    val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase()?.removeSuffix(".") ?: return SHARE_FALLBACK_FOLDER
    return SHARE_APPS.firstOrNull { (_, hosts) -> hosts.any { host == it || host.endsWith(".$it") } }?.first ?: SHARE_FALLBACK_FOLDER
}

