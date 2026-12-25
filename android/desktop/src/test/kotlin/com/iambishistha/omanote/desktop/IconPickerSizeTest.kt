package com.iambishistha.omanote.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.components.IconPickerSheet
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** On a computer the icon and colour editor is a small card, not the app column's width. */
class IconPickerSizeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theEditorStaysSmallInAWideWindow() {
        rule.setContent {
            OmanoteTheme {
                CompositionLocalProvider(com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp) {
                    IconPickerSheet("Trips", null, null, com.iambishistha.omanote.ui.icons.Phosphor.Folder, onSave = { _, _ -> }, onDismiss = {})
                    // The app's layer for dialogs on a computer.
                    com.iambishistha.omanote.platform.MenuHost()
                }
            }
        }
        rule.waitForIdle()
        val card = rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Change icon"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val width = card.right - card.left
        assertTrue("width $width", width <= 400.dp)
    }
}
