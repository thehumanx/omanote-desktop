package com.iambishistha.omanote.platform

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Hooks for the desktop's performance overlay (desktop `perf/`, on with `OMANOTE_PERF=1`). Off,
 * which is always on the phone, each probe is one boolean read and nothing else.
 */
object PerfProbe {
    @Volatile @JvmField var enabled: Boolean = false

    /** How many times each probed composable has recomposed. */
    val recompositions = ConcurrentHashMap<String, AtomicLong>()

    /** The scrolling list last put on screen, which the overlay's scripted scroll drives. */
    @Volatile var scrollTarget: Pair<String, ScrollableState>? = null

    /** When the canvas first composed with its day loaded (wall clock, ms); 0 until then. */
    @Volatile @JvmField var firstContentAt: Long = 0

    /** Where timed steps go (the desktop's start-up marks); null, so free, when the overlay is off. */
    @Volatile @JvmField var onMark: ((String) -> Unit)? = null
    private val marked = ConcurrentHashMap.newKeySet<String>()

    /** Things the overlay's keys can do that the harness can't click (open a page, a row's menu). */
    val actions = ConcurrentHashMap<String, () -> Unit>()

    /** Marks [step] the first time it happens. */
    fun markOnce(step: String) { val m = onMark ?: return; if (marked.add(step)) m(step) }
}

/** Counts this composable's recompositions under [name] (only with the overlay on). */
@Composable
fun RecomposeProbe(name: String) {
    if (!PerfProbe.enabled) return
    SideEffect { PerfProbe.recompositions.getOrPut(name) { AtomicLong() }.incrementAndGet() }
}

/** Offers [state] to the overlay's scripted scroll while this list is on screen. */
@Composable
fun ScrollProbe(name: String, state: ScrollableState) {
    if (!PerfProbe.enabled) return
    DisposableEffect(state) {
        PerfProbe.scrollTarget = name to state
        onDispose { if (PerfProbe.scrollTarget?.second === state) PerfProbe.scrollTarget = null }
    }
}

/** Offers [action] to the overlay's keys under [name] while this composable is on screen. */
@Composable
fun ActionProbe(name: String, action: () -> Unit) {
    if (!PerfProbe.enabled) return
    DisposableEffect(name) {
        PerfProbe.actions[name] = action
        onDispose { PerfProbe.actions.remove(name, action) }
    }
}
