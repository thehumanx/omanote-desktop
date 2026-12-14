package com.iambishistha.omanote.desktop

import org.junit.Test
import org.junit.Assert.assertEquals

/** A kill closes omanote the normal way; only a second one ends it at once (ProcessExit.kt). */
class StopSignalsTest {
    @Test
    fun firstSignalClosesTheWindowAndKeepsItsExitCode() {
        var stops = 0
        val forced = mutableListOf<Int>()
        val s = StopSignals(onStop = { stops++ }, onForce = { forced += it })
        assertEquals(0, s.exitCode)
        s.received(15)
        assertEquals(1, stops)
        assertEquals(143, s.exitCode)
        assertEquals(emptyList<Int>(), forced)
    }

    @Test
    fun aLaterSignalEndsAtOnce() {
        var stops = 0
        val forced = mutableListOf<Int>()
        val s = StopSignals(onStop = { stops++ }, onForce = { forced += it })
        s.received(15)
        s.received(2)
        assertEquals(1, stops)
        assertEquals(listOf(130), forced)
        assertEquals(143, s.exitCode)
    }
}
