package com.iambishistha.omanote.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder

/** A link's preview (workers/shared/link-preview.ts's LinkPreview). */
@Serializable
data class LinkPreview(
    val url: String,
    val title: String,
    val siteName: String? = null,
    val description: String? = null,
    val thumbnailUrl: String? = null,
    val faviconUrl: String? = null,
)

/** One fetched response: what the previewer reads from it. */
data class FetchedDocument(val status: Int, val finalUrl: String, val contentType: String, val body: String, val headers: Map<String, String> = emptyMap()) {
    val ok: Boolean get() = status in 200..299
}

/** A fetch that has already refused private targets on every hop. Throws on network failure; a timeout is [FetchTimeout]. */
fun interface SafeFetch {
    suspend fun fetch(url: String, headers: Map<String, String>): FetchedDocument
}

class FetchTimeout : Exception()

/** Keeps preview URLs to http(s) (httpUrlOrUndefined). */
fun httpUrlOrNull(value: String?): String? {
    if (value.isNullOrEmpty()) return null
    val parsed = WhatwgUrl.parse(value) ?: return null
    return value.takeIf { parsed.scheme == "http" || parsed.scheme == "https" }
}

private const val MAX_HTML_BYTES = 5 * 1024 * 1024

private val PREVIEW_FETCH_PROFILES = listOf(
    mapOf(
        "user-agent" to "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Safari/537.36",
        "accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "accept-language" to "en-US,en;q=0.9",
    ),
    mapOf(
        "user-agent" to "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
        "accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "accept-language" to "en-US,en;q=0.9",
    ),
)

private val KNOWN_FAVICONS = linkedMapOf(
    "youtube.com" to "https://www.youtube.com/s/desktop/b72beb2d/img/favicon_144x144.png",
    "youtu.be" to "https://www.youtube.com/s/desktop/b72beb2d/img/favicon_144x144.png",
    "youtube-nocookie.com" to "https://www.youtube.com/s/desktop/b72beb2d/img/favicon_144x144.png",
    "spotify.com" to "https://open.spotifycdn.com/cdn/images/favicon.0f31d2ea.ico",
    "x.com" to "https://abs.twimg.com/favicons/twitter.3.ico",
    "twitter.com" to "https://abs.twimg.com/favicons/twitter.3.ico",
)

private data class Patch(
    val url: String? = null,
    val title: String? = null,
    val siteName: String? = null,
    val description: String? = null,
    val thumbnailUrl: String? = null,
    val faviconUrl: String? = null,
) {
    /** mergePreview: the patch's non-empty fields win. */
    fun merge(p: Patch?): Patch = if (p == null) this else Patch(
        url = p.url.nonEmpty() ?: url,
        title = p.title.nonEmpty() ?: title,
        siteName = p.siteName.nonEmpty() ?: siteName,
        description = p.description.nonEmpty() ?: description,
        thumbnailUrl = p.thumbnailUrl.nonEmpty() ?: thumbnailUrl,
        faviconUrl = p.faviconUrl.nonEmpty() ?: faviconUrl,
    )
}

private fun String?.nonEmpty() = this?.takeIf { it.isNotEmpty() }

/** Port of createLinkPreviewer: site resolvers (YouTube, Spotify, and X, which the web never had), then meta tags, JSON-LD and oEmbed. */
class LinkPreviewer(private val safeFetch: SafeFetch) {
    private val json = Json { ignoreUnknownKeys = true }

    fun fallbackPreview(url: String): LinkPreview {
        val normalized = WhatwgUrl.parse(url)?.serialize() ?: url
        xStandInTitle(url)?.let { return LinkPreview(normalized, it, prettyHostname(url), faviconUrl = knownFavicon(url)) }
        return LinkPreview(normalized, prettyHostname(url), prettyHostname(url), faviconUrl = resolveUrlOrNull(normalized, "/favicon.ico"))
    }

    private fun isYouTube(url: String) = hostOf(url).let { it == "youtu.be" || it.endsWith("youtube.com") || it.endsWith("youtube-nocookie.com") }
    private fun isSpotify(url: String) = hostOf(url).let { it == "open.spotify.com" || it == "spotify.link" }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun oEmbed(url: String): Triple<String?, String?, String?>? {
        val response = safeFetch.fetch(url, mapOf("accept" to "application/json"))
        if (!response.ok) return null
        val o = runCatching { json.parseToJsonElement(response.body).jsonObject }.getOrNull() ?: return Triple(null, null, null)
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return Triple(s("title"), s("author_name"), s("thumbnail_url"))
    }

    private suspend fun youTube(url: String): LinkPreview? {
        val (title, author, thumb) = oEmbed("https://www.youtube.com/oembed?url=${enc(url)}&format=json") ?: return null
        return LinkPreview(url, title.nonEmpty() ?: prettyHostname(url), prettyHostname(url), author.nonEmpty(), thumb.nonEmpty(), knownFavicon(url))
    }

    private suspend fun spotify(url: String): LinkPreview? {
        val (title, author, thumb) = oEmbed("https://open.spotify.com/oembed?url=${enc(url)}") ?: return null
        return LinkPreview(url, title.nonEmpty() ?: author.nonEmpty() ?: prettyHostname(url), prettyHostname(url), author.nonEmpty(), thumb.nonEmpty(), knownFavicon(url))
    }

    /** Null when X doesn't answer, answers with nothing, or has changed the shape of its answer. */
    private suspend fun x(url: String, link: XLink): LinkPreview? {
        val response = safeFetch.fetch(link.sourceUrl, PREVIEW_FETCH_PROFILES.first())
        if (!response.ok) return null
        val details = (if (link.postId == null) readXProfile(json, response.body, link.handle!!) else readXPost(json, response.body, link.handle)) ?: return null
        return LinkPreview(url, details.title, prettyHostname(url), details.description, details.pictureUrl, knownFavicon(url))
    }

    private suspend fun oEmbedPreview(url: String, oEmbedUrl: String): Patch? {
        val (title, author, thumb) = oEmbed(oEmbedUrl) ?: return null
        val favicon = runCatching { siteFavicon(url) }.getOrNull()
        return Patch(url, title.nonEmpty() ?: author.nonEmpty() ?: prettyHostname(url), prettyHostname(url), author.nonEmpty(), thumb.nonEmpty(), favicon)
    }

    private fun pickString(value: JsonElement?): String? = when (value) {
        is JsonPrimitive -> if (value.isString) decodeHtmlEntities(value.content.trim()) else null
        is JsonArray -> value.firstNotNullOfOrNull { pickString(it)?.takeIf { s -> s.isNotEmpty() } }
        is JsonObject -> listOf("url", "contentUrl", "@id").firstNotNullOfOrNull { k -> (value[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { decodeHtmlEntities(it.trim()) }?.takeIf { it.isNotEmpty() } }
        else -> null
    }

    private fun jsonLd(html: String, baseUrl: String): Patch {
        var title: String? = null
        var description: String? = null
        var thumbnail: String? = null
        for (m in Regex("<script[^>]+type=[\"']application/ld\\+json[\"'][^>]*>([\\s\\S]*?)</script>", RegexOption.IGNORE_CASE).findAll(html)) {
            val raw = m.groupValues[1].trim()
            if (raw.isEmpty()) continue
            val cleaned = raw.replace(Regex("^\\s*<!\\[CDATA\\[", RegexOption.IGNORE_CASE), "").replace(Regex("]]>\\s*$", RegexOption.IGNORE_CASE), "").trim()
            val parsed = runCatching { json.parseToJsonElement(cleaned) }.getOrNull() ?: continue
            val nodes = mutableListOf<JsonObject>()
            fun enqueue(node: JsonElement) {
                val o = node as? JsonObject ?: return
                (o["@graph"] as? JsonArray)?.forEach(::enqueue)
                nodes += o
            }
            if (parsed is JsonArray) parsed.forEach(::enqueue) else enqueue(parsed)
            for (node in nodes) {
                if (title.isNullOrEmpty()) title = pickString(node["headline"]).nonEmpty() ?: pickString(node["name"])
                if (description.isNullOrEmpty()) description = pickString(node["description"])
                if (thumbnail.isNullOrEmpty()) thumbnail = pickString(node["thumbnailUrl"]).nonEmpty() ?: pickString(node["image"])
                if (!title.isNullOrEmpty() && !description.isNullOrEmpty() && !thumbnail.isNullOrEmpty()) break
            }
            if (!title.isNullOrEmpty() && !description.isNullOrEmpty() && !thumbnail.isNullOrEmpty()) break
        }
        return Patch(title = title, description = description, thumbnailUrl = resolveUrl(baseUrl, thumbnail))
    }

    private fun meta(html: String, baseUrl: String): Patch {
        val siteName = extractMeta(html, "og:site_name")
        val pageTitle = Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.trim()
        val title = extractMeta(html, "og:title").nonEmpty() ?: extractMeta(html, "twitter:title").nonEmpty()
            ?: pageTitle.nonEmpty()?.let { decodeHtmlEntities(it) }.nonEmpty() ?: siteName.nonEmpty() ?: prettyHostname(baseUrl)
        val description = extractMeta(html, "og:description").nonEmpty() ?: extractMeta(html, "twitter:description").nonEmpty() ?: extractMeta(html, "description").nonEmpty()
        val thumbnail = resolveUrl(baseUrl, extractMeta(html, "og:image")) ?: resolveUrl(baseUrl, extractMeta(html, "twitter:image")) ?: resolveUrl(baseUrl, extractMeta(html, "twitter:image:src"))
        return Patch(title = title, siteName = siteName, description = description, thumbnailUrl = thumbnail, faviconUrl = chooseBestFaviconUrl(html, baseUrl))
    }

    private fun isBotChallenge(html: String, doc: FetchedDocument): Boolean =
        doc.headers.entries.any { it.key.equals("cf-mitigated", true) && it.value == "challenge" } ||
            ("cf-browser-verification" in html && "Just a moment" in html) ||
            "Enable JavaScript and cookies to continue" in html ||
            "Checking if the site connection is secure" in html ||
            "_Incapsula_Resource" in html

    /** fetchHtmlDocument: each request profile in turn; a timeout tries the next, any other failure gives up. */
    private suspend fun fetchHtml(url: String): FetchedDocument? {
        for (headers in PREVIEW_FETCH_PROFILES) {
            try {
                val doc = safeFetch.fetch(url, headers)
                if (!doc.ok || "text/html" !in doc.contentType) continue
                if (doc.body.length > MAX_HTML_BYTES) continue
                if (isBotChallenge(doc.body, doc)) continue
                return doc
            } catch (e: FetchTimeout) {
                continue
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return null
            }
        }
        return null
    }

    private suspend fun siteFavicon(url: String): String? {
        val doc = fetchHtml(url) ?: return resolveUrlOrNull(url, "/favicon.ico")
        return chooseBestFaviconUrl(doc.body, doc.finalUrl.ifEmpty { url })
    }

    private suspend fun fromHtml(url: String, html: String, allowFollowUps: Boolean = true): LinkPreview {
        var preview = Patch(url = url).merge(meta(html, url)).merge(jsonLd(html, url))
        val oembedLink = extractLinkTags(html).firstNotNullOfOrNull { tag ->
            val rel = extractAttribute(tag, "rel")?.lowercase()
            val type = extractAttribute(tag, "type")?.lowercase()
            val href = extractAttribute(tag, "href")
            if (rel != null && type != null && href != null && "alternate" in rel && type == "application/json+oembed") href else null
        }
        if (oembedLink != null) {
            preview = preview.merge(runCatching { oEmbedPreview(url, resolveUrl(url, oembedLink) ?: oembedLink) }.getOrNull())
        }
        if (allowFollowUps && preview.title.isNullOrBlank()) {
            val amp = extractLinkTags(html).firstNotNullOfOrNull { tag ->
                val rel = extractAttribute(tag, "rel")?.lowercase() ?: return@firstNotNullOfOrNull null
                extractAttribute(tag, "href")?.takeIf { rel.split(Regex("\\s+")).contains("amphtml") }
            }
            val ampUrl = amp?.let { resolveUrl(url, it) }
            if (ampUrl != null && ampUrl != url) {
                fetchHtml(ampUrl)?.let { doc ->
                    val p = fromHtml(doc.finalUrl.ifEmpty { ampUrl }, doc.body, false)
                    preview = preview.merge(Patch(p.url, p.title, p.siteName, p.description, p.thumbnailUrl, p.faviconUrl))
                }
            }
        }
        return LinkPreview(
            url = preview.url.nonEmpty() ?: url,
            title = preview.title.nonEmpty() ?: prettyHostname(url),
            siteName = preview.siteName.nonEmpty() ?: prettyHostname(url),
            description = preview.description.nonEmpty(),
            thumbnailUrl = preview.thumbnailUrl.nonEmpty(),
            faviconUrl = preview.faviconUrl.nonEmpty(),
        )
    }

    /** A best-effort preview for a public http(s) URL. */
    suspend fun preview(url: String): LinkPreview {
        val normalized = WhatwgUrl.parse(url)?.serialize() ?: url
        var result: LinkPreview? = null
        if (isYouTube(normalized)) result = runCatching { youTube(normalized) }.getOrNull()
        if (result == null && isSpotify(normalized)) result = runCatching { spotify(normalized) }.getOrNull()
        // X's own page is empty, so it's never the next thing to try.
        xLinkOf(normalized)?.let { link -> result = runCatching { x(normalized, link) }.getOrNull() ?: fallbackPreview(normalized) }
        if (result == null) {
            val doc = fetchHtml(normalized)
            result = if (doc != null) fromHtml(doc.finalUrl.ifEmpty { normalized }, doc.body) else fallbackPreview(normalized)
        }
        return result!!.copy(thumbnailUrl = httpUrlOrNull(result.thumbnailUrl), faviconUrl = httpUrlOrNull(result.faviconUrl))
    }
}

/** The icon of a site whose own is hard to find. */
internal fun knownFavicon(url: String): String? {
    val host = hostOf(url).removePrefix("www.")
    return KNOWN_FAVICONS.entries.firstOrNull { (domain, _) -> host == domain || host.endsWith(".$domain") }?.value
}

private fun hostOf(url: String) = WhatwgUrl.parse(url)?.host ?: ""
