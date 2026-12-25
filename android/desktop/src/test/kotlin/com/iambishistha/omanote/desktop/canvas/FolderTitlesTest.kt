package com.iambishistha.omanote.desktop.canvas

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import com.iambishistha.omanote.domain.DayGroup
import com.iambishistha.omanote.domain.FolderTarget
import com.iambishistha.omanote.ui.canvas.FeedRow
import com.iambishistha.omanote.ui.canvas.FeedRowContent
import com.iambishistha.omanote.ui.canvas.LocalShowFolderTitles
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Settings → Canvas → Folder names: off, a folder's tab gives way to a gap. */
class FolderTitlesTest {
    @get:Rule val rule = createComposeRule()

    private fun show(titles: Boolean) {
        val group = DayGroup.Folder("todo:work", "Work", null, null, FolderTarget("todo", "work"), emptyList(), 1)
        rule.setContent {
            OmanoteTheme {
                CompositionLocalProvider(LocalShowFolderTitles provides titles) {
                    FeedRowContent(FeedRow.FolderTab(group, tip = false), androidx.compose.runtime.mutableStateMapOf(), onOpenFolder = {}, page = {}, artifact = { _, _ -> })
                }
            }
        }
    }

    @Test fun onByDefaultTheTabNamesTheFolder() {
        show(titles = true)
        assertEquals(1, rule.onAllNodesWithContentDescription("Open Work").fetchSemanticsNodes().size)
    }

    @Test fun offOnlyAGapIsLeft() {
        show(titles = false)
        assertEquals(0, rule.onAllNodesWithContentDescription("Open Work").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithTag("folder-gap").fetchSemanticsNodes().size)
    }
}
