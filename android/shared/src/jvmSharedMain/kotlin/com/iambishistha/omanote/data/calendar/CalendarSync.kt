package com.iambishistha.omanote.data.calendar

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What the calendar is doing, for Settings. */
sealed interface CalendarStatus {
    data object Idle : CalendarStatus
    data object Syncing : CalendarStatus
    /** No connection, or Google is busy: it tries again by itself. */
    data object Waiting : CalendarStatus
}

/**
 * Google Calendar, both ways, while omanote is open (spec 2026-12-24-calendar-sync-design): on opening,
 * every [everyMs], [settleMs] after a change, when a meeting ends, and on "Sync now".
 */
class CalendarSync(
    private val db: OmanoteDb,
    private val repos: Repositories,
    http: CalendarHttp,
    private val auth: CalendarAuth,
    private val todos: TodoActions,
    private val clock: Clock,
    private val everyMs: Long = 5 * 60_000L,
    private val settleMs: Long = 3_000L,
) {
    private val api = GoogleCalendarApi(http, auth)
    private val state = CalendarStateStore(db.calendar())
    private val pull = CalendarPull(db, repos, api, todos, state, clock)
    private val push = CalendarPush(db, repos, api, state, clock)
    private val ticker = MeetingTicker(db, repos, clock)
    private val turn = Mutex()
    private val nudge = Channel<Unit>(Channel.CONFLATED)
    private val doing = MutableStateFlow<CalendarStatus>(CalendarStatus.Idle)
    /** Google asked not to be called before this. */
    @Volatile private var notBefore = 0L
    /** How many times in a row it was busy without saying for how long: each wait is twice the last, up to an hour. */
    private var busy = 0

    val settings: Flow<CalendarSettings> = state.flow.distinctUntilChanged()
    val status: StateFlow<CalendarStatus> = doing

    /**
     * Once signed in: takes note of how everything looks now, so only what changes from here is sent.
     * Signing in again to the same account carries on where it was.
     */
    suspend fun connect() {
        val address = api.primary().id
        val account = accountKey(address)
        turn.withLock {
            if (state.get().account == account) {
                state.set(CalendarStateStore.SIGN_IN, null)
            } else {
                val shapes = push.shapes()
                db.transaction {
                    db.calendar().clearAllState()
                    db.calendar().clearBaseline()
                    db.calendar().insertBaseline(shapes)
                    // Deleted here while disconnected: its event stays in Google.
                    for (link in db.calendar().all().map { it.row }) if (link.account == account && link.deletedAt == null) {
                        val gone = if (link.itemKind == "event") db.events().get(link.itemId)?.row?.deletedAt else db.todos().get(link.itemId)?.row?.deletedAt
                        if (gone != null) repos.calendarLinks.softDelete(link.id)
                    }
                    state.set(CalendarStateStore.ADDRESS, address)
                    state.set(CalendarStateStore.CONNECTED, clock.now().toString())
                    state.set(CalendarStateStore.ACCOUNT, account)
                }
            }
            notBefore = 0
        }
        nudge.trySend(Unit)
    }

    /** Stops here. The todos stay in omanote and the events stay in Google. */
    suspend fun disconnect() = turn.withLock {
        auth.forget()
        db.transaction { db.calendar().clearAllState(); db.calendar().clearBaseline() }
        doing.value = CalendarStatus.Idle
    }

    suspend fun setPaused(paused: Boolean) { state.set(CalendarStateStore.PAUSED, if (paused) "1" else null); if (!paused) nudge.trySend(Unit) }

    suspend fun setTickMeetings(on: Boolean) { state.set(CalendarStateStore.TICK, if (on) null else "0"); if (on) nudge.trySend(Unit) }

    /** "Sync now": the loop goes round at once. */
    fun syncSoon() { nudge.trySend(Unit) }

    /** One pass of the loop. The ms until there's something to do again, or null. */
    suspend fun syncNow(): Long? = turn.withLock {
        val settings = state.get()
        val account = settings.account ?: return@withLock null
        var next: Long? = null
        fun soon(ms: Long?) { if (ms != null) next = minOf(next ?: ms, ms) }
        val google = !settings.paused && !settings.needsSignIn && clock.now() >= notBefore
        if (!google && notBefore > clock.now()) soon(notBefore - clock.now())
        var trouble: CalendarTrouble? = null
        if (google) {
            doing.value = CalendarStatus.Syncing
            trouble = talk { val changed = pull.run(account); if (changed.isNotEmpty()) todos.notifyChanged(changed) }
        }
        try {
            if (settings.tickMeetings) {
                val (ticked, untilNext) = ticker.run()
                if (ticked.isNotEmpty()) todos.notifyChanged(ticked)
                soon(untilNext)
            }
            if (google && trouble == null) trouble = talk { soon(push.run(account)); pull.watchOmanote() }
            if (google && trouble == null) busy = 0
            if (google && trouble == null) state.set(CalendarStateStore.LAST, clock.now().toString())
        } finally {
            doing.value = if (trouble == null || trouble is CalendarTrouble.SignInNeeded) CalendarStatus.Idle else CalendarStatus.Waiting
        }
        if (trouble is CalendarTrouble.SlowDown) soon(notBefore - clock.now())
        next
    }

    private suspend fun talk(block: suspend () -> Unit): CalendarTrouble? = try {
        block(); null
    } catch (e: CalendarTrouble) {
        if (e is CalendarTrouble.SlowDown) notBefore = clock.now() + (e.waitMs ?: (60_000L shl minOf(busy++, 6)).coerceAtMost(3_600_000L))
        if (e is CalendarTrouble.SignInNeeded) state.set(CalendarStateStore.SIGN_IN, "1")
        // The omanote calendar may have gone: look for it again next time.
        if (e is CalendarTrouble.NotFound) state.set(CalendarStateStore.CALENDAR, null)
        e
    }

    /** Runs until [scope] or the returned job is cancelled. */
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope): Job = scope.launch {
        launch {
            combine(repos.todos.observeLive(), repos.todos.observeTrash(), repos.events.observeLive(), repos.events.observeTrash()) { a, b, c, d ->
                a.map { it.id to shapeOf(it) to it.status } to b.map { it.id } to c.map { it.id to shapeOf(it, it.label) } to d.map { it.id }
            }.distinctUntilChanged().drop(1).debounce(settleMs).collect { nudge.trySend(Unit) }
        }
        while (true) {
            // Nothing here may take the app down with it; the next pass starts afresh.
            val next = try { syncNow() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { doing.value = CalendarStatus.Waiting; null }
            withTimeoutOrNull((next ?: everyMs).coerceIn(250, everyMs)) { nudge.receive() }
        }
    }
}
