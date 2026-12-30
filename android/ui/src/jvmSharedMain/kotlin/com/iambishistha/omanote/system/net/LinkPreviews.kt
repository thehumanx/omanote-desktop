package com.iambishistha.omanote.system.net

import com.iambishistha.omanote.data.db.LinkPreviewEntity
import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.LinkPreviewer
import com.iambishistha.omanote.domain.isAllowedPreviewTarget
import com.iambishistha.omanote.domain.isEmptyXPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/** The spec: a link-preview fetch gives up after 8 seconds. */
const val LINK_PREVIEW_TIMEOUT_MS = 8_000L

/**
 * Link previews, cached in Room like the web's Dexie `linkPreviews`. A fetch that only produced
 * the fallback (offline, a timeout, a failure) isn't cached, so the next look tries again.
 */
class LinkPreviews(
    private val db: OmanoteDb,
    private val previewer: LinkPreviewer,
    private val clock: Clock,
    private val timeoutMs: Long = LINK_PREVIEW_TIMEOUT_MS,
    private val allow: (String) -> Boolean = ::isAllowedPreviewTarget,
) {
    fun cached(url: String): Flow<LinkPreview?> = db.linkPreviews().observe(url).map { it?.usable() }

    fun fallback(url: String): LinkPreview = previewer.fallbackPreview(url)

    suspend fun get(url: String): LinkPreview? {
        db.linkPreviews().get(url)?.usable()?.let { return it }
        val fallback = previewer.fallbackPreview(url)
        // A refused address gets no site icon either: the icon would be fetched from the same host.
        if (!allow(url)) return fallback.copy(faviconUrl = null)
        val fetched = withTimeoutOrNull(timeoutMs) { runCatching { previewer.preview(url) }.getOrNull() } ?: return fallback
        if (fetched != fallback) {
            db.linkPreviews().upsert(LinkPreviewEntity(url, fetched.title, fetched.siteName, fetched.description, fetched.thumbnailUrl, fetched.faviconUrl, clock.now()))
        }
        return fetched
    }

    /** Null for one saved from X's empty page, so it's fetched again and replaced. */
    private fun LinkPreviewEntity.usable() = toPreview().takeUnless { isEmptyXPreview(url, title, description, thumbnailUrl) }

    private fun LinkPreviewEntity.toPreview() = LinkPreview(url, title, siteName, description, thumbnailUrl, faviconUrl)
}
