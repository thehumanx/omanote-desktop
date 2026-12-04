package com.iambishistha.omanote.ui.hints

import android.content.SharedPreferences
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The first-use tips (spec 2026-11-15-android-hints-design), in priority order: when two are due,
 * the earlier one shows first. Each says one thing about the control it points at.
 */
enum class HintId(val text: String) {
    FOLDER_TAB(com.iambishistha.omanote.platform.forDevice("Tap to file it in a folder.", "Click to file it in a folder.")),
    OPEN_FOLDER(com.iambishistha.omanote.platform.forDevice("Tap a folder to open it.", "Click a folder to open it.")),
    /** On "New page" once a note in the composer runs past six lines. */
    LONG_NOTE("Running long? Start a page instead."),
    /** On the avatar once one hashtag is on three items; its words name the tag (see [HintStore.offer]). */
    EXPLORE_TAG(""),
}

/**
 * Which tips have been seen (on this device only) and which one to show now. Screens [offer] a tip
 * when its moment comes and [withdraw] it when they leave, each as its own owner (two screens can
 * offer the same tip while one slides in over the other); doing the thing calls [done], which
 * remembers it for good, and a tap elsewhere calls [hide], which lasts until it's offered again.
 * [current] is the earliest tip that's offered, not hidden and not yet seen.
 */
class HintStore(private val prefs: SharedPreferences) {
    private val offered = mutableMapOf<HintId, MutableSet<Any>>()
    private val hidden = mutableSetOf<HintId>()
    private val _current = MutableStateFlow<HintId?>(null)
    val current: StateFlow<HintId?> = _current

    fun isSeen(id: HintId): Boolean =
        prefs.getBoolean(key(id), false)

    private val texts = mutableMapOf<HintId, String>()

    /** What [id]'s bubble says: the words it was offered with, else its own. */
    fun textOf(id: HintId): String = texts[id] ?: id.text

    fun offer(id: HintId, owner: Any = Unit, text: String? = null) {
        if (text != null) texts[id] = text
        offered.getOrPut(id) { mutableSetOf() }.add(owner)
        hidden.remove(id)
        refresh()
    }

    fun withdraw(id: HintId, owner: Any = Unit) {
        val owners = offered[id] ?: return
        if (owners.remove(owner) && owners.isEmpty()) offered.remove(id)
        refresh()
    }

    /** Hides [id] without marking it seen, until a screen offers it again. */
    fun hide(id: HintId) { if (hidden.add(id)) refresh() }

    fun done(id: HintId) {
        if (!isSeen(id)) prefs.edit().putBoolean(key(id), true).apply()
        offered.remove(id)
        hidden.remove(id)
        refresh()
    }

    private val _paused = MutableStateFlow(0)
    /** How many dialogs and sheets are up; the shell's tips wait while any is (see [PauseTips]). */
    val paused: StateFlow<Int> = _paused
    fun pause() { _paused.value++ }
    fun resume() { _paused.value = (_paused.value - 1).coerceAtLeast(0) }

    /** "Show tips again": every tip comes back as you meet its moment. */
    fun reset() {
        prefs.edit().apply { HintId.entries.forEach { remove(key(it)) } }.apply()
        refresh()
    }

    private fun refresh() {
        _current.value = HintId.entries.firstOrNull { it in offered && it !in hidden && !isSeen(it) }
    }

    private fun key(id: HintId) = "hint.${id.name.lowercase()}"
}

/** The app's tips, for any screen or component to offer and complete. Null outside the shell (tests, onboarding). */
val LocalHints = staticCompositionLocalOf<HintStore?> { null }

/** Holds the shell's tips back while this (a dialog, menu or sheet in its own window) is up. */
@androidx.compose.runtime.Composable
fun PauseTips() {
    val hints = LocalHints.current ?: return
    androidx.compose.runtime.DisposableEffect(hints) { hints.pause(); onDispose { hints.resume() } }
}
