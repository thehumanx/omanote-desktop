package com.iambishistha.omanote.domain.share

import kotlinx.serialization.Serializable

/**
 * A link that opens a page in a browser (spec 2026-12-30-share-a-page-design). Synced between paired devices, so any
 * of them can update or stop it. It only changes when someone chooses something: what each device has sent is its own
 * business ([com.iambishistha.omanote.data.share.ShareLocalEntity]), or an upload here could undo a stop made there.
 */
@Serializable
data class PageShare(
    /** The id in the link. */
    val id: String,
    val pageId: String,
    /** The key in the link, after the "#". The server never sees it. */
    val key: String,
    /** Changes and stops the link. */
    val secret: String,
    /** How saved links look to readers: one of [com.iambishistha.omanote.domain.LINK_STYLES]. */
    val linkStyle: String,
    val endsAt: Long? = null,
    /** When the style or the end was last chosen. */
    val chosenAt: Long = 0,
    /** Someone pressed Stop, and the server hasn't confirmed it yet. */
    val stopping: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val deletedAt: Long? = null,
) {
    val link: String get() = "https://omanote.com/share/$id#$key"

    /** Never in a log or an error. */
    override fun toString() = "PageShare($id)"
}
