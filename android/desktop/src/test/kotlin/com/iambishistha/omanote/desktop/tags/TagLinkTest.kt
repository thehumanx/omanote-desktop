package com.iambishistha.omanote.desktop.tags

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.iambishistha.omanote.ui.components.LocalOpenTag
import com.iambishistha.omanote.ui.components.RichTextPreview
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The owner: a tag on the canvas should take you to its tag. */
class TagLinkTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aTapOnATagInANoteOpensThatTag() {
        val opened = mutableListOf<String>()
        rule.setContent {
            OmanoteTheme(dark = false) {
                CompositionLocalProvider(LocalOpenTag provides { opened += it }) {
                    RichTextPreview("#trip", Modifier.testTag("note"))
                }
            }
        }
        rule.onNodeWithTag("note").performClick()
        rule.waitForIdle()
        assertEquals(listOf("trip"), opened)
    }
}
