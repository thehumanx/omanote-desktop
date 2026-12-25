package com.iambishistha.omanote.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import com.iambishistha.omanote.ui.shell.Route
import com.iambishistha.omanote.ui.shell.SectionCounts
import com.iambishistha.omanote.ui.shell.SideNav
import com.iambishistha.omanote.ui.shell.SideNavMode
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Hovering an icon in the narrow sidebar shows its name without moving any row. */
@OptIn(ExperimentalTestApi::class)
class SideNavHoverTest {
    @get:Rule val rule = createComposeRule()

    @Test fun hoveringAnIconDoesNotShiftTheRows() {
        rule.setContent {
            OmanoteTheme(dark = false) {
                SideNav(SideNavMode.RAIL, Route.Canvas, SectionCounts(0, 0, 0, 0), "Sam", onSelect = {}, onProfile = {}, onSearch = null)
            }
        }
        val before = rule.onNodeWithContentDescription("Pages").getBoundsInRoot()
        rule.onNodeWithContentDescription("Notes").performMouseInput { moveTo(center) }
        rule.waitForIdle()
        rule.onNodeWithText("Notes").assertExists()
        assertEquals(before, rule.onNodeWithContentDescription("Pages").getBoundsInRoot())
    }

    /** The owner: the dot on the photo needs explaining. Resting on the photo says what it means. */
    @Test fun hoveringThePhotoExplainsTheSyncDot() {
        rule.setContent {
            OmanoteTheme(dark = false) {
                androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.sync.LocalSyncMark provides com.iambishistha.omanote.ui.sync.SyncMarkState(hasPeers = true, connected = false)) {
                    SideNav(SideNavMode.FULL, Route.Canvas, SectionCounts(0, 0, 0, 0), "Sam", onSelect = {}, onProfile = {}, onSearch = null)
                }
            }
        }
        val tip = "Your paired device isn't connected. Open omanote on both, on the same Wi-Fi, to sync."
        rule.onNodeWithTag("sync-dot", useUnmergedTree = true).performMouseInput { moveTo(center) }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.onNodeWithText(tip).assertExists()
    }
}
