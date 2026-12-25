package com.iambishistha.omanote.desktop

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.concurrent.thread

/** D-17: one omanote at a time on one data folder. */
class OneCopyTest {
    private val dir = Files.createTempDirectory("omanote").toFile()
    private val first = OneCopy(dir)

    @After fun close() { first.release(); dir.deleteRecursively() }

    @Test fun aSecondCopyAsksTheFirstToShowItselfAndLeaves() {
        assertTrue(first.claim())
        assertFalse("nobody has asked yet", first.asked())
        var stay: Boolean? = null
        val second = thread { stay = OneCopy(dir).claim(5_000) }
        val until = System.nanoTime() + 5_000_000_000
        while (!first.asked() && System.nanoTime() < until) Thread.sleep(20)
        second.join()
        assertFalse(stay!!)
        assertFalse("asked once", first.asked())
    }

    /** An update opens the new omanote while the old one is still closing. */
    @Test fun itWaitsForACopyThatIsClosing() {
        assertTrue(first.claim())
        val closing = thread { Thread.sleep(400); first.release() }
        val next = OneCopy(dir)
        assertTrue(next.claim(5_000))
        closing.join()
        assertFalse("nothing left asking", next.asked())
        next.release()
    }

    @Test fun aCopyThatNeverAnswersStillHoldsItsFolder() {
        assertTrue(first.claim())
        assertFalse(OneCopy(dir).claim(300))
    }
}
