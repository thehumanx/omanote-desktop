package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.platform.MenuHost
import com.iambishistha.omanote.ui.components.ODialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A dialog card on a computer: centred at a readable width over a dim, as the phone's dialog window is. */
class DesktopDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aDialogCardIsCentredAndClosesOnAClickOutside() {
        var open by mutableStateOf(true)
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                if (open) ODialog(onDismissRequest = { open = false }) { Text("the card", Modifier.fillMaxWidth().height(120.dp)) }
                MenuHost()
            }
        }
        val window = rule.onRoot().getBoundsInRoot()
        val card = rule.onNodeWithTag("desktop-dialog").getBoundsInRoot()
        assertTrue("not wider than 520dp: ${card.right - card.left}", card.right - card.left <= 520.dp)
        assertEquals("centred across", (window.left + window.right) / 2, (card.left + card.right) / 2)
        assertEquals("centred down", (window.top + window.bottom) / 2, (card.top + card.bottom) / 2)
        // A click on the card keeps it; one on the dim closes it.
        rule.onNodeWithText("the card").performTouchInput { click() }
        assertTrue(open)
        rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(5f, 5f)) }
        rule.waitForIdle()
        assertEquals(false, open)
    }
}
