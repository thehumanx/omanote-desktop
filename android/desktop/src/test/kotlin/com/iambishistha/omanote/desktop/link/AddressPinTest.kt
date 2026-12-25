package com.iambishistha.omanote.desktop.link

import com.iambishistha.omanote.ui.shell.SideTabs
import com.iambishistha.omanote.ui.shell.addressPin
import com.iambishistha.omanote.ui.shell.pinAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The owner: pinning a link saved it to the canvas as a bookmark. A pin now holds just its address. */
class AddressPinTest {
    @Test fun anAddressPinKeepsItsAddressAndTitle() {
        val pin = addressPin("https://example.com/a,b|c?x=1", "Read, later | soon")
        assertEquals("https://example.com/a,b|c?x=1" to "Read, later | soon", pinAddress(pin))
        assertNull("a bookmark's id isn't an address pin", pinAddress("bookmark_123"))
    }

    @Test fun pinningByAddressSavesNoBookmarkAndOutlivesTheBookmarkCheck() {
        var saved: List<String> = emptyList()
        val tabs = SideTabs(emptyList(), emptyList()) { _, links -> saved = links }
        tabs.pinAddress("https://example.com/read", "Read")
        tabs.pinAddress("https://www.example.com/read/", "Again")
        assertEquals("one pin per page", 1, tabs.links.size)
        assertNotNull(tabs.pinnedAddress("http://example.com/read"))
        tabs.keepOnly(pageIds = null, linkIds = emptySet())
        assertEquals(1, tabs.links.size)
        assertEquals(tabs.links.toList(), saved)
        tabs.unpin(tabs.pinnedAddress("https://example.com/read")!!)
        assertEquals(0, tabs.links.size)
    }
}
