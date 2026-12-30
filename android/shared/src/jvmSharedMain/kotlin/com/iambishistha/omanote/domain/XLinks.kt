package com.iambishistha.omanote.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * X (Twitter) answers a page request with an empty page titled "X", so its links are read from the
 * addresses its embeds use. The profile one is undocumented and allows about 30 requests a while.
 */

/** A profile ([postId] null) or a post on X. [handle] is null for x.com/i/status/…, which doesn't say whose it is. */
internal data class XLink(val handle: String?, val postId: String?) {
    val sourceUrl: String
        get() = if (postId == null) "https://syndication.twitter.com/srv/timeline-profile/screen-name/$handle"
        // Only the plain form of a post's address is known there: no /photo/1, no /i/web/status.
        else "https://publish.twitter.com/oembed?omit_script=1&url=" + java.net.URLEncoder.encode("https://x.com/${handle ?: "i"}/status/$postId", "UTF-8")
}

/** What X says about a link. */
internal data class XDetails(val title: String, val description: String?, val pictureUrl: String?)

private val X_HOSTS = setOf("x.com", "twitter.com")
private val HANDLE = Regex("[A-Za-z0-9_]{1,15}")
private val POST_ID = Regex("[0-9]{1,20}")

/** X's own pages, which look like handles. */
private val X_PAGES = setOf(
    "i", "home", "explore", "search", "settings", "notifications", "messages", "login", "logout", "signup",
    "compose", "intent", "share", "hashtag", "tos", "privacy", "about", "download", "jobs",
)
private val PROFILE_TABS = setOf("with_replies", "media", "likes", "highlights", "articles", "followers", "following")

/** The titles X's empty page has had. */
private val EMPTY_X_TITLES = setOf("X", "X (formerly Twitter)")

internal fun xLinkOf(url: String): XLink? {
    val parsed = WhatwgUrl.parse(url) ?: return null
    if (parsed.host.lowercase().removePrefix("www.").removePrefix("mobile.") !in X_HOSTS) return null
    val parts = parsed.path.split('/').filter { it.isNotEmpty() }
    val first = parts.firstOrNull() ?: return null
    if (first == "i") {
        val rest = if (parts.getOrNull(1) == "web") parts.drop(2) else parts.drop(1)
        return rest.getOrNull(1)?.takeIf { rest[0] == "status" && POST_ID.matches(it) }?.let { XLink(null, it) }
    }
    if (!HANDLE.matches(first) || first.lowercase() in X_PAGES) return null
    return when (parts.getOrNull(1)) {
        null, in PROFILE_TABS -> XLink(first, null)
        "status" -> parts.getOrNull(2)?.takeIf { POST_ID.matches(it) }?.let { XLink(first, it) }
        else -> null
    }
}

/** A preview saved from X's empty page: it says nothing about the link, so it's fetched again. */
fun isEmptyXPreview(url: String, title: String, description: String?, thumbnailUrl: String?): Boolean =
    description.isNullOrBlank() && thumbnailUrl.isNullOrBlank() && title.trim() in EMPTY_X_TITLES && xLinkOf(url) != null

/** What stands in for an X link's title until X answers: its @handle. Null for any other link. */
fun xStandInTitle(url: String): String? = xLinkOf(url)?.let { link -> link.handle?.let { "@$it" } ?: prettyHostname(url) }

private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { decodeHtmlEntities(it).trim() }?.takeIf { it.isNotEmpty() }

/** The profile page's posts each carry their author: the first one by [handle] says who they are. */
internal fun readXProfile(json: Json, body: String, handle: String): XDetails? {
    val at = body.indexOf("id=\"__NEXT_DATA__\"").takeIf { it >= 0 } ?: return null
    val start = body.indexOf('>', at) + 1
    val end = body.indexOf("</script>", start).takeIf { start > 0 && it >= 0 } ?: return null
    val entries = json.parseToJsonElement(body.substring(start, end))["props"]["pageProps"]["timeline"]["entries"] as? JsonArray ?: return null
    val user = entries.map { it["content"]["tweet"]["user"] }.firstOrNull { it["screen_name"].text().equals(handle, ignoreCase = true) } ?: return null
    val name = user["name"].text() ?: return null
    // "_normal" is 48 pixels wide; the card's picture is larger.
    val picture = user["profile_image_url_https"].text()?.replace(Regex("_normal(?=\\.\\w+$)"), "_400x400")
    return XDetails("$name (@${user["screen_name"].text()})", user["description"].text(), picture)
}

internal fun readXPost(json: Json, body: String, handle: String?): XDetails? {
    val answer = json.parseToJsonElement(body)
    val name = answer["author_name"].text() ?: return null
    val by = answer["author_url"].text()?.trimEnd('/')?.substringAfterLast('/')?.takeIf { HANDLE.matches(it) } ?: handle
    val html = (answer["html"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    val words = Regex("<p\\b[^>]*>([\\s\\S]*?)</p>").find(html)?.groupValues?.get(1).orEmpty()
        // The link X adds for a post's own picture, which says nothing.
        .replace(Regex("<a\\b[^>]*>pic\\.(?:twitter|x)\\.com/[^<]*</a>"), "")
        .replace(Regex("<br\\s*/?>"), " ")
        .replace(Regex("<[^>]+>"), "")
        .let(::decodeHtmlEntities).replace(Regex("\\s+"), " ").trim()
    return XDetails(if (by != null) "$name (@$by) on X" else "$name on X", words.ifEmpty { null }, null)
}
