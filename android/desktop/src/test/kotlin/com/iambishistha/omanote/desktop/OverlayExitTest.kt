package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.iambishistha.omanote.platform.MenuHost
import com.iambishistha.omanote.ui.components.ODialog
import org.junit.Rule
import org.junit.Test

/** On desktop a closed sheet or composer animates out (no dialog window to do it), then leaves. */
class OverlayExitTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aClosedDialogAnimatesOutThenLeaves() {
        var open by mutableStateOf(true)
        rule.setContent {
            Box {
                if (open) ODialog(onDismissRequest = { open = false }) { Text("the sheet") }
                MenuHost()
            }
        }
        rule.onNodeWithText("the sheet").assertExists()
        rule.mainClock.autoAdvance = false
        open = false
        rule.mainClock.advanceTimeBy(64)
        rule.onNodeWithText("the sheet").assertExists()
        // Once the clock runs on, the closing animation ends and the layer leaves.
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("the sheet").assertDoesNotExist()
    }
}
