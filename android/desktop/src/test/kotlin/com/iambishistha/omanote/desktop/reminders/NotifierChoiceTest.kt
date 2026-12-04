package com.iambishistha.omanote.desktop.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifierChoiceTest {
    @Test fun eachSystemGetsItsOwnNotifier() {
        assertSame(LinuxNotifier, notifierFor("Linux"))
        assertSame(WindowsNotifier, notifierFor("Windows 11"))
        assertSame(MacNotifier, notifierFor("Mac OS X"))
    }

    @Test fun theMacCommandEscapesQuotesAndBackslashes() {
        assertEquals(
            listOf("osascript", "-e", "display notification \"Pay \\\"rent\\\" \\\\ now\" with title \"Reminder\""),
            osascriptCommand("Reminder", "Pay \"rent\" \\ now"),
        )
    }

    @Test fun onlyLinuxNeedsNotifySend() {
        assertTrue(notificationsAvailable("Mac OS X", ""))
        assertFalse(notificationsAvailable("Linux", "/nowhere"))
    }
}
