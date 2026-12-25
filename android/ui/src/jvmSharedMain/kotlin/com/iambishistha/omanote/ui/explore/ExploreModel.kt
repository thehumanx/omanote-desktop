package com.iambishistha.omanote.ui.explore

import com.iambishistha.omanote.domain.outsidePages
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.DayData
import com.iambishistha.omanote.domain.HASHTAG_GRAPH_USAGE_LIMIT
import com.iambishistha.omanote.domain.HashtagCount
import com.iambishistha.omanote.domain.HashtagUsage
import com.iambishistha.omanote.domain.hashtagCounts
import com.iambishistha.omanote.domain.hashtagUsages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class ExploreState(val tags: List<HashtagCount>, val usages: List<HashtagUsage>, val live: DayData?, val loading: Boolean, val allUsages: List<HashtagUsage> = usages)

/** One thing a tag lives in, for the tagged-items sheet: newest first. */
sealed interface TaggedArtifact {
    val createdAt: Long
    /** Names the item in a list, whatever its place there. */
    val key: String
    data class NoteItem(val note: com.iambishistha.omanote.domain.Note) : TaggedArtifact { override val createdAt get() = note.createdAt; override val key get() = "note:${note.id}" }
    data class TodoItem(val todo: com.iambishistha.omanote.domain.Todo) : TaggedArtifact { override val createdAt get() = todo.createdAt; override val key get() = "todo:${todo.id}" }
    data class EventItem(val event: com.iambishistha.omanote.domain.EventEntry) : TaggedArtifact { override val createdAt get() = event.createdAt; override val key get() = "event:${event.id}" }
}

/** HashtagGraph's data: every tag in use (listAllUserHashtags) and its usages, built on the device. */
/**
 * [work] is where the hashtags are read out of every artifact: off the UI thread in the app, where
 * it took up to 400 ms on each change. Left empty (the caller's thread) in tests.
 */
class ExploreModel(repos: Repositories, scope: CoroutineScope, work: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext) {
    val filter = MutableStateFlow<List<String>>(emptyList())
    val selected = MutableStateFlow<String?>(null)

    /** Leaving Explore: no filter, nothing selected (the web's state lives in the screen). */
    fun reset() {
        filter.value = emptyList()
        selected.value = null
    }

    val state: StateFlow<ExploreState> = combine(repos.todos.observeLive(), repos.notes.observeLive(), repos.bookmarks.observeLive(), repos.events.observeLive(), repos.pages.observeLive()) { t, n, b, e, p -> DayData(t, n, b, e, p).outsidePages() }
        .map { live ->
            val usages = hashtagUsages(live)
            ExploreState(hashtagCounts(usages), usages.take(HASHTAG_GRAPH_USAGE_LIMIT), live, loading = false, allUsages = usages)
        }
        .flowOn(work)
        .stateIn(scope, SharingStarted.Eagerly, ExploreState(emptyList(), emptyList(), null, loading = true))

    /** The selected tag's notes, todos and events (pages aren't listed, as on the web), newest first. */
    fun artifactsFor(tag: String, s: ExploreState): List<TaggedArtifact> {
        val live = s.live ?: return emptyList()
        val keys = s.usages.filter { it.hashtagName == tag }.map { it.artifactType to it.artifactId }.toSet()
        val out = mutableListOf<TaggedArtifact>()
        live.notes.filter { ("note" to it.id) in keys }.forEach { out += TaggedArtifact.NoteItem(it) }
        live.todos.filter { ("todo" to it.id) in keys && it.deletedAt == null }.forEach { out += TaggedArtifact.TodoItem(it) }
        live.events.filter { ("event" to it.id) in keys && it.deletedAt == null }.forEach { out += TaggedArtifact.EventItem(it) }
        return out.sortedByDescending { it.createdAt }
    }
}
