package com.iambishistha.omanote.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The right end of a section's large heading, which the screen under it fills with its own controls.
 * Kept per screen: while screens cross-fade both are alive, and one coming back mid-fade is reused
 * without filling the slot again, so a single shared slot could keep the other screen's controls.
 */
class HeadingActionsSlot {
    val byScreen = mutableStateMapOf<Any, @Composable () -> Unit>()
    /** What stands right after the title (the week's ‹ Today ›), for the few screens that have it. */
    val afterTitle = mutableStateMapOf<Any, @Composable () -> Unit>()
}

val LocalHeadingActions = staticCompositionLocalOf<HeadingActionsSlot?> { null }

/** Which screen this is (the shell's key for it), so its heading controls are filed under it. */
val LocalScreenKey = staticCompositionLocalOf<Any> { Unit }

/**
 * Puts [content] on the heading's row, beside the title, the way the canvas has its avatar there.
 * Returns false where there's no heading (a screen shown on its own), so the caller draws the
 * controls in its own row instead.
 */
@Composable
fun HeadingActions(content: @Composable () -> Unit): Boolean = intoHeading(content) { it.byScreen }

/** Puts [content] right after the heading's title; gone when the caller stops composing it. */
@Composable
fun AfterHeading(content: @Composable () -> Unit): Boolean = intoHeading(content) { it.afterTitle }

@Composable
private fun intoHeading(content: @Composable () -> Unit, place: (HeadingActionsSlot) -> MutableMap<Any, @Composable () -> Unit>): Boolean {
    val slot = place(LocalHeadingActions.current ?: return false)
    val screen = LocalScreenKey.current
    // Handed over after every composition of the screen, so the heading redraws with the screen's
    // latest state (a value read here, like the view mode).
    val owner = androidx.compose.runtime.remember { arrayOfNulls<@Composable () -> Unit>(1) }
    androidx.compose.runtime.SideEffect {
        // A fresh wrapper each time: Compose keeps a composable lambda as one object and swaps its
        // body in place, so handing over [content] itself looks like no change to the heading.
        val mine: @Composable () -> Unit = { content() }
        owner[0] = mine
        slot[screen] = mine
    }
    DisposableEffect(slot, screen) {
        onDispose { if (slot[screen] === owner[0]) slot.remove(screen) }
    }
    return true
}

/** A layer the shell draws over the whole screen (status and navigation bars too), under its add pill: an open folder. */
class ShellOverlaySlot {
    var content: (@Composable () -> Unit)? by mutableStateOf(null)
    /** Whether the screen behind should be frosted: true only while a folder is open, not while it folds back. */
    var frosted: Boolean by mutableStateOf(false)
}

val LocalShellOverlay = staticCompositionLocalOf<ShellOverlaySlot?> { null }

/** Puts [content] in the shell's full-screen layer; false where there's no shell (draw it yourself). */
@Composable
fun ShellOverlay(active: Boolean, content: @Composable () -> Unit, frosted: Boolean = active): Boolean {
    val slot = LocalShellOverlay.current ?: return false
    DisposableEffect(slot, frosted) {
        slot.frosted = frosted
        onDispose { slot.frosted = false }
    }
    val latest by rememberUpdatedState(content)
    DisposableEffect(slot, active) {
        val mine: @Composable () -> Unit = { latest() }
        if (active) slot.content = mine
        onDispose { if (slot.content === mine) slot.content = null }
    }
    return true
}
