package com.iambishistha.omanote.desktop.canvas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.components.QuickReturnState
import com.iambishistha.omanote.ui.components.ShowAtTop
import com.iambishistha.omanote.ui.components.quickReturn
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The canvas's header (the day, its date and counts) comes back whenever the day is at its top. */
class HeaderAtTopTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theHeaderShowsWhenTheListIsBackAtItsTopWithoutAScrollUp() {
        val header = QuickReturnState()
        lateinit var list: LazyListState
        rule.setContent {
            list = rememberLazyListState()
            header.ShowAtTop(list)
            Column(Modifier.fillMaxSize().nestedScroll(header.connection)) {
                Box(Modifier.quickReturn(header)) { Text("Today", Modifier.fillMaxWidth().height(80.dp)) }
                LazyColumn(Modifier.weight(1f).testTag("day"), state = list) {
                    items(100) { Text("Row $it", Modifier.height(40.dp)) }
                }
            }
        }
        rule.onNodeWithTag("day").performTouchInput { swipeUp() }
        rule.onNodeWithTag("day").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue("hidden ${header.hidden}", header.hidden > 0f)
        // Back at the top by a jump (as when rows go away or the day changes), with no scroll up.
        rule.runOnIdle { runBlocking { list.scrollToItem(0) } }
        rule.waitForIdle()
        assertEquals(0f, header.hidden, 0.5f)
    }
}
