package com.iambishistha.omanote.desktop.tags

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.AnnotatedString
import com.iambishistha.omanote.ui.components.TAG_WASH
import com.iambishistha.omanote.ui.components.hashtagAnnotated
import com.iambishistha.omanote.ui.components.rememberHashtagHighlight
import com.iambishistha.omanote.ui.components.richTextAnnotated
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The owner: a tag looked one way while typing and another once saved. Now one look, washed in a rounded box. */
class TagLookTest {
    @get:Rule val rule = createComposeRule()

    private fun look(s: AnnotatedString, tag: String): Pair<Color?, String?> {
        val at = s.text.indexOf(tag)
        val ink = s.spanStyles.lastOrNull { it.start <= at && it.end >= at + tag.length && it.item.color != Color.Unspecified }?.item?.color
        val wash = s.getStringAnnotations(TAG_WASH, at, at + tag.length).singleOrNull()?.item
        return ink to wash
    }

    @Test fun typingAndSavedShowATagAlike() {
        lateinit var typed: AnnotatedString
        lateinit var saved: AnnotatedString
        lateinit var event: AnnotatedString
        rule.setContent {
            OmanoteTheme(dark = true) {
                typed = rememberHashtagHighlight().filter(AnnotatedString("Pack for the #trip")).text
                saved = richTextAnnotated("Pack for the #trip")
                event = hashtagAnnotated("Pack for the #trip")
            }
        }
        rule.waitForIdle()
        val want = look(saved, "#trip")
        assertTrue("saved has an ink and a wash: $want", want.first != null && want.second != null)
        assertEquals(want, look(typed, "#trip"))
        assertEquals(want, look(event, "#trip"))
        for (s in listOf(typed, saved, event)) assertTrue("no square background left", s.spanStyles.none { it.item.background != Color.Unspecified })
    }
}
