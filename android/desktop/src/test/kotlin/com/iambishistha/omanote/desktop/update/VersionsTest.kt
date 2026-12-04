package com.iambishistha.omanote.desktop.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionsTest {
    @Test fun comparesNumbersNotText() {
        assertTrue(Versions.isNewer("1.0.10", "1.0.9"))
        assertTrue(Versions.isNewer("v1.1.0", "1.0.9"))
    }

    @Test fun theSameOrOlderIsNotNewer() {
        assertFalse(Versions.isNewer("1.0.0", "1.0.0"))
        assertFalse(Versions.isNewer("0.9.9", "1.0.0"))
    }

    @Test fun somethingUnreadableIsNeverNewer() {
        assertFalse(Versions.isNewer("garbage", "1.0.0"))
        assertFalse(Versions.isNewer("1.0", "1.0.0"))
    }
}
