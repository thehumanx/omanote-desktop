package com.iambishistha.omanote.system.reminders

import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.toDateKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Today's date key, kept current while the app runs: it moves at local midnight and
 * whenever the time zone changes, so the canvas re-files to the new day without a restart.
 */
class TodayTicker(private val clock: Clock, zoneChanges: Flow<Unit>, scope: CoroutineScope) {
    private val key = MutableStateFlow(current())
    val todayKey: StateFlow<String> = key

    init {
        @OptIn(ExperimentalCoroutinesApi::class)
        scope.launch {
            merge(flowOf(Unit), zoneChanges).collectLatest {
                while (true) {
                    key.value = current()
                    // Checked each minute too: a delay stops while a computer sleeps, and the date doesn't.
                    delay(minOf(millisToNextMidnight(), CHECK_MS))
                }
            }
        }
    }

    private companion object { const val CHECK_MS = 60_000L }

    private fun current() = toDateKey(clock.now(), clock.zone)

    private fun millisToNextMidnight(): Long {
        val now = clock.now()
        val today = Instant.ofEpochMilli(now).atZone(clock.zone).toLocalDate()
        val next = today.plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli()
        return maxOf(1L, next - now)
    }
}

/** Ticks at the top of every hour, when the canvas greeting's time of day can change. */
fun hourlyTicks(clock: Clock): Flow<Unit> = flow {
    while (true) {
        val now = clock.now()
        val next = Instant.ofEpochMilli(now).atZone(clock.zone).truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
        delay(maxOf(1L, next - now))
        emit(Unit)
    }
}
