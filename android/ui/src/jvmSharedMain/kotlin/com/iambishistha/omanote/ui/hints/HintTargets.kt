package com.iambishistha.omanote.ui.hints

import com.iambishistha.omanote.domain.DayGroup

/** Which canvas folder the open-folder tip points at: the first one. */
fun folderHintTarget(groups: List<DayGroup>): String? {
    return groups.filterIsInstance<DayGroup.Folder>().firstOrNull()?.folderKey
}

/** A hashtag on at least [min] different items, worth pointing out Explore for; null when none is. */
fun tagWorthExploring(usages: List<com.iambishistha.omanote.domain.HashtagUsage>, min: Int = 3): String? =
    usages.groupBy { it.hashtagName }.entries.firstOrNull { (_, uses) -> uses.map { it.artifactId }.distinct().size >= min }?.key

/** A note long enough to suggest a page instead: more than six lines. */
fun isLongNote(markdown: String): Boolean = markdown.trimEnd().lines().size > 6
