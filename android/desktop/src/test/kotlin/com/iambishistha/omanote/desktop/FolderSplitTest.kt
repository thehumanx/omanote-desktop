package com.iambishistha.omanote.desktop

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.iambishistha.omanote.ui.folders.FolderGallery
import com.iambishistha.omanote.ui.folders.FolderMenuEntry
import com.iambishistha.omanote.ui.folders.FolderViewMode
import com.iambishistha.omanote.ui.folders.GallerySort
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.LocalSideNavMode
import com.iambishistha.omanote.ui.shell.SideNavMode
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** With the sidebar showing, an open folder sits beside the folder list instead of lifting over it. */
class FolderSplitTest {
    @get:Rule val rule = createComposeRule()

    private var closed = 0

    private fun show(mode: SideNavMode) {
        rule.setContent {
            OmanoteTheme {
                CompositionLocalProvider(LocalSideNavMode provides mode) {
                    FolderGallery(
                        pinned = emptyList(),
                        unpinned = listOf("Work", "Home", "Trips"),
                        sort = GallerySort("Name", false, listOf("Name")) {},
                        viewMode = FolderViewMode.List,
                        onViewMode = {},
                        openKey = "Home",
                        onClose = { closed++ },
                        menuOf = { listOf(FolderMenuEntry(Phosphor.PencilSimple, "Rename") {}) },
                        expanded = { name, m -> Text("inside $name", m) },
                        row = { Text(it) },
                        card = { Text(it) },
                    )
                }
            }
        }
    }

    @Test fun anOpenFolderSitsBesideTheList() {
        show(SideNavMode.FULL)
        rule.onNodeWithContentDescription("Open folder").assertExists()
        rule.onNodeWithText("inside Home").assertExists()
        // Every folder stays listed; the open one is also the pane's header.
        rule.onNodeWithText("Work").assertExists()
        rule.onNodeWithText("Trips").assertExists()
        rule.onAllNodesWithText("Home").assertCountEquals(2)
        // Its actions are buttons, not behind "⋯".
        rule.onNodeWithContentDescription("Rename").assertExists()
        rule.onNodeWithContentDescription("Close folder").performClick()
        assertEquals(1, closed)
    }

    @Test fun withoutTheSidebarItLiftsAsOnThePhone() {
        show(SideNavMode.NONE)
        rule.onNodeWithContentDescription("Open folder").assertDoesNotExist()
        rule.onNodeWithText("inside Home").assertExists()
    }
}
