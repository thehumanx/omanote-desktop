package com.iambishistha.omanote.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
}
