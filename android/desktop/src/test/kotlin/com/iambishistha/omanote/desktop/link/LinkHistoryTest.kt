package com.iambishistha.omanote.desktop.link

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The panel's own record of where it's been, for Back's and Forward's lists. */
class LinkHistoryTest {
    private fun LinkHistory.urls() = entries.map { it.url }

    @Test fun followingLinksAddsSteps() {
        val h = LinkHistory().apply { reset("https://a.com") }
        h.loaded("https://a.com", atStart = true)
        h.loaded("https://a.com/b", atStart = false)
        h.loaded("https://a.com/c", atStart = false)
        assertEquals(listOf("https://a.com", "https://a.com/b", "https://a.com/c"), h.urls())
        assertEquals(listOf(-1, -2), h.behind().map { it.first })
        assertEquals("https://a.com/b", h.behind().first().second.url)
    }

    @Test fun backMovesAlongAndANewLinkCutsTheRestOff() {
        val h = LinkHistory().apply { reset("https://a.com") }
        h.loaded("https://a.com/b", atStart = false); h.loaded("https://a.com/c", atStart = false)
        h.go(-2); h.loaded("https://a.com", atStart = true)
        assertEquals(0, h.index)
        assertEquals(listOf(1, 2), h.ahead().map { it.first })
        h.loaded("https://a.com/d", atStart = false)
        assertEquals(listOf("https://a.com", "https://a.com/d"), h.urls())
    }

    @Test fun aRedirectFromTheFirstAddressIsNoNewStep() {
        val h = LinkHistory().apply { reset("http://a.com") }
        h.loaded("https://www.a.com/home", atStart = true)
        assertEquals(listOf("https://www.a.com/home"), h.urls())
        h.loaded("https://www.a.com/home", atStart = true) // a reload
        assertEquals(1, h.entries.size)
    }

    @Test fun readsThePagesBackgroundColour() {
        assertEquals(Color(255, 255, 255), parseCssColour("\"rgb(255, 255, 255)\""))
        assertEquals(Color(18, 18, 20), parseCssColour("rgba(18, 18, 20, 1)"))
        assertNull(parseCssColour("rgba(0, 0, 0, 0)"))
        assertNull(parseCssColour("transparent"))
        assertNull(parseCssColour(null))
    }
}
