package com.iambishistha.omanote.desktop.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import androidx.compose.ui.unit.dp

class LinkPanelStateTest {
    @Test fun opensAndCloses() {
        val s = LinkPanelState()
        assertNull(s.url)
        s.open("https://a")
        assertEquals("https://a", s.url)
        s.close()
        assertNull(s.url)
    }

    @Test fun aSecondLinkReplacesThePage() {
        val s = LinkPanelState()
        s.open("https://a"); s.open("https://b")
        assertEquals("https://b", s.url)
        assertEquals(2, s.revision)
    }

    @Test fun theSameLinkAgainReloads() {
        val s = LinkPanelState()
        s.open("https://a"); s.open("https://a")
        assertEquals(2, s.revision)
    }

    @Test fun theAddressShowsTheHostThenThePath() {
        assertEquals("example.com" to "/a/b?x=1", addressParts("https://www.example.com/a/b?x=1"))
        assertEquals("example.com" to "", addressParts("https://example.com/"))
        assertEquals("not a url" to "", addressParts("not a url"))
    }

    @Test fun aPinMatchesTheSamePageWrittenDifferently() {
        assert(sameLink("https://www.iambishistha.com/thoughts/design/", "http://iambishistha.com/thoughts/design"))
        assert(!sameLink("https://iambishistha.com/thoughts/design", "https://iambishistha.com/thoughts"))
    }

    @Test fun thePageSplitKeepsBothCardsTheirRoom() {
        val room = 1000.dp
        assertEquals(600.dp, com.iambishistha.omanote.ui.shell.pageSplitLeft(room, 600.dp))
        assertEquals(com.iambishistha.omanote.ui.shell.PAGE_SPLIT_LEFT_MIN, com.iambishistha.omanote.ui.shell.pageSplitLeft(room, 100.dp))
        assertEquals(room - com.iambishistha.omanote.ui.shell.PAGE_BESIDE_MIN, com.iambishistha.omanote.ui.shell.pageSplitLeft(room, 900.dp))
    }
}
