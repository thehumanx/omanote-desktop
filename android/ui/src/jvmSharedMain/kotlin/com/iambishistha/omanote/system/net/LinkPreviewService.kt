package com.iambishistha.omanote.system.net

import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.ui.components.LinkPreviewSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * The app's LinkPreviewSource: cached previews, a fetch that fills the cache, and a bookmark's
 * preview written to its row in the background (AppProvider's bookmark/create follow-up). A fetch
 * that only gets the fallback leaves the bookmark as it was, to be tried again next time it shows.
 */
class LinkPreviewService(private val previews: LinkPreviews, private val bookmarks: BookmarkActions, private val scope: CoroutineScope) : LinkPreviewSource {
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())

    override fun cached(url: String): Flow<LinkPreview?> = previews.cached(url)

    override suspend fun fetch(url: String): LinkPreview? = previews.get(url)

    override fun fillBookmark(bookmark: Bookmark) {
        if (!inFlight.add(bookmark.id)) return
        scope.launch {
            try {
                val preview = previews.get(bookmark.url) ?: return@launch
                if (preview != previews.fallback(bookmark.url)) bookmarks.applyPreview(bookmark.id, preview)
            } finally {
                inFlight.remove(bookmark.id)
            }
        }
    }
}
