package com.iambishistha.omanote.desktop

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.components.HoverTip
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Rule
import org.junit.Test

/** An icon button's name shows in a tip once the pointer rests on it, and goes when it leaves. */
@OptIn(ExperimentalTestApi::class)
class HoverTipTest {
    @get:Rule val rule = createComposeRule()

    @Test fun showsAfterAMomentAndGoesOnLeaving() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            OmanoteTheme(dark = false) {
                Box(Modifier.size(200.dp)) {
                    val hover = remember { MutableInteractionSource() }
                    val hovered by hover.collectIsHoveredAsState()
                    Box(Modifier.size(32.dp).testTag("button").hoverable(hover)) { HoverTip("Copy link", hovered) }
                }
            }
        }
        rule.onNodeWithTag("button").performMouseInput { moveTo(center) }
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithText("Copy link").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Copy link").assertExists()
        rule.onNodeWithTag("button").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(150f, 150f)) }
        rule.mainClock.advanceTimeBy(50)
        rule.onNodeWithText("Copy link").assertDoesNotExist()
    }
}
