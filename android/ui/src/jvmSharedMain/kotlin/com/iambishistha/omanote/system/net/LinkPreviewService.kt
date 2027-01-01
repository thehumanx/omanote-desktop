package com.iambishistha.omanote.system.net

import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.xStandInTitle
import com.iambishistha.omanote.ui.components.LinkPreviewSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * The app's LinkPreviewSource: cached previews, a fetch that fills the cache, and a bookmark's
 * preview written to its row in the background (AppProvider's bookmark/create follow-up). A fetch
 * that only gets the fallback leaves the bookmark as it was, to be tried again next time it shows.
 * An X link is called by its @handle meanwhile, and tried again only after a while: X limits how often.
 */
class LinkPreviewService(private val previews: LinkPreviews, private val bookmarks: BookmarkActions, private val scope: CoroutineScope) : LinkPreviewSource {
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())

    private val seen = object : LinkedHashMap<String, LinkPreview>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LinkPreview>?) = size > SEEN_MAX
    }
    private val missing = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val fetching = java.util.concurrent.ConcurrentHashMap<String, Deferred<LinkPreview?>>()

    override fun cached(url: String): Flow<LinkPreview?> = previews.cached(url).onEach { p -> if (p != null) synchronized(seen) { seen[url] = p } }

    override fun remembered(url: String): LinkPreview? = synchronized(seen) { seen[url] }

    override fun knownMissing(url: String): Boolean {
        val at = missing[url] ?: return false
        if (System.currentTimeMillis() - at < MISSING_RETRY_MS) return true
        missing.remove(url)
        return false
    }

    /**
     * One fetch per link at a time, in the app's scope: a row scrolled out of view no longer cancels
     * it (and starts it over on the way back), and every row showing the link waits on the same one.
     */
    override suspend fun fetch(url: String): LinkPreview? {
        val job = fetching.computeIfAbsent(url) {
            scope.async {
                try {
                    previews.get(url).also { p ->
                        if (p == null || p == previews.fallback(url)) missing[url] = System.currentTimeMillis()
                        else synchronized(seen) { seen[url] = p }
                    }
                } finally {
                    fetching.remove(url)
                }
            }
        }
        return job.await()
    }

    /** What the site itself says about a link, or null when it couldn't be asked: a stand-in isn't worth a card. */
    suspend fun found(url: String): LinkPreview? = fetch(url)?.takeIf { it.copy(faviconUrl = null) != previews.fallback(url).copy(faviconUrl = null) }

    override fun fillBookmark(bookmark: Bookmark) {
        if (!inFlight.add(bookmark.id)) return
        scope.launch {
            try {
                val url = bookmark.url
                val fallback = previews.fallback(url)
                val standIn = xStandInTitle(url)
                val preview = if (standIn != null && knownMissing(url)) fallback else previews.get(url) ?: return@launch
                if (preview != fallback) {
                    bookmarks.applyPreview(bookmark.id, preview)
                } else if (standIn != null) {
                    missing.putIfAbsent(url, System.currentTimeMillis())
                    if (bookmark.title != standIn) bookmarks.applyPreview(bookmark.id, fallback)
                }
            } finally {
                inFlight.remove(bookmark.id)
            }
        }
    }
}

/** How many previews the session keeps in memory for rows scrolled back into view. */
private const val SEEN_MAX = 500

/** A link found to have no preview is tried again after this long (it may have been offline). */
private const val MISSING_RETRY_MS = 5 * 60_000L
