package com.iambishistha.omanote.ui.tour

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What a step's spotlight sits on (spec 2026-11-17-android-walkthrough-design, "The seven steps"). */
enum class TourTarget { CAPTURE, COMPOSER, KINDS, TICK, SWIPE, HOLD, DATE, PULL, SECTIONS }

/** What the person did, as the screens and the practice session report it. */
enum class TourEvent { ComposerOpened, ComposerClosed, ItemSaved, TodoTicked, RowSwiped, RowMenuClosed, DayChanged, PullClosed, SectionsClosed }

/**
 * The tour's steps, in order. Each ends only on [finishedBy]: the whole of what its card asks. The
 * spotlight lights [target]; the card points at [pointAt], when that's a smaller part of it.
 */
enum class TourStep(val target: TourTarget, val text: String, val finishedBy: TourEvent, val pointAt: TourTarget = target, /** False for a step about a touch gesture a computer doesn't have. */ val onDesktop: Boolean = true) {
    CAPTURE(TourTarget.CAPTURE, com.iambishistha.omanote.platform.forDevice("Tap here to add a thought.", "Click here to add a thought."), TourEvent.ComposerOpened),
    COMPOSE(TourTarget.COMPOSER, com.iambishistha.omanote.platform.forDevice("Choose what it is: a todo, note, bookmark or event. Type it, then tap the tick to save.", "Choose what it is: a todo, note, bookmark or event. Type it, then press Enter or click the tick to save."), TourEvent.ItemSaved, pointAt = TourTarget.KINDS),
    TICK(TourTarget.TICK, com.iambishistha.omanote.platform.forDevice("Finished a todo? Tap its circle to tick it off.", "Finished a todo? Click its circle to tick it off."), TourEvent.TodoTicked),
    SWIPE(TourTarget.SWIPE, "Swipe a todo to the left to delete it. You can undo it right after.", TourEvent.RowSwiped, onDesktop = false),
    HOLD(TourTarget.HOLD, com.iambishistha.omanote.platform.forDevice("Press and hold a todo to edit or delete it.", "Right-click a todo to edit or delete it."), TourEvent.RowMenuClosed),
    DATE(TourTarget.DATE, com.iambishistha.omanote.platform.forDevice("Tap the date to pick another day and see what you saved then.", "Click the date to pick another day and see what you saved then."), TourEvent.DayChanged),
    // The whole page is lit (a pull can start anywhere); the card sits under the date. Ends when the
    // pulled row closes again, so the next card never lands on the open row.
    PULL(TourTarget.PULL, "Pull the page down to switch between Today, Todos, Notes, Bookmarks and Events. Tap the page to put it back.", TourEvent.PullClosed, pointAt = TourTarget.DATE, onDesktop = false),
    SECTIONS(TourTarget.SECTIONS, com.iambishistha.omanote.platform.forDevice("You can also tap the circle in the top corner to open all your sections and settings.", "Your sections are in the sidebar; click your name at the top for the theme, background and help."), TourEvent.SectionsClosed),
}

/** The steps this device gets (a computer skips the touch-only ones). */
val TOUR_STEPS: List<TourStep> = TourStep.entries.filter { !com.iambishistha.omanote.platform.isDesktop || it.onDesktop }

val TOUR_STEP_COUNT = TOUR_STEPS.size

sealed interface TourPhase {
    data object Off : TourPhase
    data object Intro : TourPhase
    /** [number] is 1-based, for "N of 8". */
    data class Step(val step: TourStep, val number: Int) : TourPhase
    data object End : TourPhase
}

/** Where the tour is: Intro, then each step in turn as its event arrives, then End. */
class TourRunner {
    private val _phase = MutableStateFlow<TourPhase>(TourPhase.Off)
    val phase: StateFlow<TourPhase> = _phase

    fun start() { _phase.value = TourPhase.Intro }

    fun begin() { _phase.value = TourPhase.Step(TOUR_STEPS.first(), 1) }

    /** Advances when [event] is what the current step waits for; anything else is ignored. */
    fun report(event: TourEvent) {
        val now = _phase.value as? TourPhase.Step ?: return
        // The composer closed (dragged down, a rotation) before anything was saved: back to opening it,
        // so the step's card never points at a composer that isn't there.
        if (event == TourEvent.ComposerClosed) {
            if (now.step == TourStep.COMPOSE) _phase.value = TourPhase.Step(TourStep.CAPTURE, 1)
            return
        }
        if (event != now.step.finishedBy) return
        val next = TOUR_STEPS.getOrNull(now.number)
        _phase.value = if (next == null) TourPhase.End else TourPhase.Step(next, now.number + 1)
    }

    fun finish() { _phase.value = TourPhase.Off }

    fun skip() { _phase.value = TourPhase.Off }
}

/** The running tour, for screens to report to. Null outside the practice canvas. */
val LocalTour = staticCompositionLocalOf<TourRunner?> { null }

/** Ends the tour (Skip, Done, Back), for hosts in other windows (the composer's). */
val LocalTourLeave = staticCompositionLocalOf<() -> Unit> { {} }

/** Practice items that are a step's target (the todo to tick, swipe, hold), by id. */
val LocalTourItemTargets = staticCompositionLocalOf<Map<String, TourTarget>> { emptyMap() }

/** The app's own background scene, for the intro and end cards to stand on as a screen of their own. */
val LocalTourBackdrop = staticCompositionLocalOf<@androidx.compose.runtime.Composable () -> Unit> { {} }
