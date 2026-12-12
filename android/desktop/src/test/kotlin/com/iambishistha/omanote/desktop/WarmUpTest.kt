package com.iambishistha.omanote.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** The start-up warm-up runs the composer offscreen on throwaway data and leaves nothing behind. */
class WarmUpTest {
    @Test fun warmsUpOffscreenAndCleansUp() {
        val dir = Files.createTempDirectory("omanote-warmup").toFile()
        assertTrue(warmUp(dir))
        assertFalse("its throwaway data is gone", dir.exists())
    }
}
