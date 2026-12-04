package com.iambishistha.omanote.domain

/** Port of src/lib/pinned-folders.ts: a folder list's pinned and unpinned halves, each keeping the caller's order. */
data class PinnedFolderGroups<T>(val pinned: List<T>, val unpinned: List<T>, val hasPinned: Boolean)

fun <T> groupByPinned(items: List<T>, isPinned: (T) -> Boolean): PinnedFolderGroups<T> {
    val (pinned, unpinned) = items.partition(isPinned)
    return PinnedFolderGroups(pinned, unpinned, pinned.isNotEmpty())
}
