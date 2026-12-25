package com.iambishistha.omanote.ui.insights

import com.iambishistha.omanote.domain.outsidePages
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.DayData
import com.iambishistha.omanote.domain.Insights
import com.iambishistha.omanote.domain.InsightsPeriod
import com.iambishistha.omanote.domain.computeInsights
import com.iambishistha.omanote.domain.FollowThrough
import com.iambishistha.omanote.domain.Recap
import com.iambishistha.omanote.domain.Resurface
import com.iambishistha.omanote.domain.finishingDays
import com.iambishistha.omanote.domain.finishingHours
import com.iambishistha.omanote.domain.followThrough
import com.iambishistha.omanote.domain.recap
import com.iambishistha.omanote.domain.resurface
import com.iambishistha.omanote.domain.previousWindow
import com.iambishistha.omanote.domain.windowStart
import com.iambishistha.omanote.domain.tickedItself
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** InsightsScreen's data: useLocalInsights over every row, deleted ones included, for the chosen period. */
class InsightsModel(repos: Repositories, private val clock: Clock, scope: CoroutineScope) {
    val period = MutableStateFlow(InsightsPeriod.WEEK)

    private val rows = combine(
        // A meeting that ticked itself isn't something you finished.
        combine(repos.todos.observeLive(), repos.todos.observeTrash(), repos.calendarLinks.observeLive()) { l, t, links ->
            val byItem = links.filter { it.tickedAt != null }.associateBy { it.itemId }
            (l + t).filterNot { it.tickedItself(byItem[it.id]) }
        },
        combine(repos.notes.observeLive(), repos.notes.observeTrash()) { l, t -> l + t },
        combine(repos.bookmarks.observeLive(), repos.bookmarks.observeTrash()) { l, t -> l + t },
        combine(repos.events.observeLive(), repos.events.observeTrash()) { l, t -> l + t },
    ) { t, n, b, e -> DayData(t, n, b, e, emptyList()).outsidePages() }
    private val history = repos.history.observe()
    /** Ticks now and at every local midnight, so "today", overdue and resurface move on with the day. */
    private val midnight = kotlinx.coroutines.flow.flow {
        while (true) {
            emit(Unit)
            kotlinx.coroutines.delay(com.iambishistha.omanote.domain.millisUntilNextMidnight(clock.now(), clock.zone) + 1_000)
        }
    }

    private val folders = combine(repos.noteFolders.observeLive(), repos.bookmarkCategories.observeLive()) { n, c -> n to c }

    val state: StateFlow<Insights?> = combine(rows, history, folders, period, midnight) { d, history, f, p, _ ->
        val now = clock.now()
        val start = windowStart(p, now, clock.zone)
        computeInsights(d, history, f.first, f.second, start, previousWindow(p, start, clock.zone), now, clock.zone)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The habit measures beside [state]: recap, follow-through, finishing rhythm and resurface. */
    val habits: StateFlow<Habits?> = combine(rows, history, period, midnight) { d, history, p, _ ->
        val now = clock.now()
        val zone = clock.zone
        val start = windowStart(p, now, zone)
        Habits(
            recap = recap(d, history, start, previousWindow(p, start, zone), now, zone, p),
            followThrough = followThrough(d.todos, start, now, zone),
            finishingHours = finishingHours(d.todos, start, now, zone),
            finishingDays = finishingDays(d.todos, start, now, zone),
            resurface = resurface(d, now, zone),
        )
    }.stateIn(scope, SharingStarted.Eagerly, null)
}

/** What [InsightsModel.habits] holds for the chosen period. */
data class Habits(
    val recap: Recap,
    val followThrough: FollowThrough,
    val finishingHours: List<Int>,
    val finishingDays: List<Int>,
    val resurface: Resurface,
)
