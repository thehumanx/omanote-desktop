package com.iambishistha.omanote.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import com.iambishistha.omanote.ui.scene.BackgroundChoice
import com.iambishistha.omanote.ui.scene.BackgroundPreviewer
import com.iambishistha.omanote.ui.scene.PREVIEW_OPTIONS
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** On a computer, a two-finger swipe (a sideways scroll) steps through the backgrounds, one per swipe. */
@OptIn(ExperimentalTestApi::class)
class BackgroundSwipeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aSidewaysSwipeStepsOneBackgroundEachWay() {
        val start = PREVIEW_OPTIONS[2].first
        var choice by mutableStateOf(BackgroundChoice(start, "plain", "light"))
        rule.setContent {
            OmanoteTheme(dark = false) {
                BackgroundPreviewer(choice, onChange = { choice = it }, button = "Use this", onConfirm = {})
            }
        }
        // One swipe to the right, as a touchpad sends it (many small events): one step.
        rule.onNodeWithTag("background-pager").performMouseInput { repeat(6) { scroll(0.3f, ScrollWheel.Horizontal); advanceEventTime(16) } }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(PREVIEW_OPTIONS[3].first, choice.scene)
        // A later swipe the other way steps back.
        rule.onNodeWithTag("background-pager").performMouseInput { advanceEventTime(1_000); repeat(6) { scroll(-0.3f, ScrollWheel.Horizontal); advanceEventTime(16) } }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(start, choice.scene)
    }

    /** Linux's XWayland/X11 Java: a sideways touchpad swipe arrives as mouse buttons 4 and 5 (Back, Forward), not a scroll. */
    @Test fun linuxSidewaysButtonsStepToo() {
        val start = PREVIEW_OPTIONS[2].first
        var choice by mutableStateOf(BackgroundChoice(start, "plain", "light"))
        rule.setContent {
            OmanoteTheme(dark = false) {
                BackgroundPreviewer(choice, onChange = { choice = it }, button = "Use this", onConfirm = {})
            }
        }
        // A swipe sends a burst of presses: one step.
        rule.onNodeWithTag("background-pager").performMouseInput { repeat(5) { press(androidx.compose.ui.test.MouseButton(4)); release(androidx.compose.ui.test.MouseButton(4)); advanceEventTime(16) } }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(PREVIEW_OPTIONS[3].first, choice.scene)
        rule.onNodeWithTag("background-pager").performMouseInput { advanceEventTime(1_000); repeat(5) { press(androidx.compose.ui.test.MouseButton(3)); release(androidx.compose.ui.test.MouseButton(3)); advanceEventTime(16) } }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(start, choice.scene)
    }
}
