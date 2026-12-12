package com.iambishistha.omanote.desktop

import com.iambishistha.omanote.platform.RemoteImageCache
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemoteImageCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    // A link's picture used to live only in memory: every launch downloaded it again.
    @Test fun aPictureIsFetchedOnceAcrossRestarts() {
        val dir = tmp.newFolder("image-cache")
        var fetches = 0
        val fetch = { fetches++; byteArrayOf(1, 2, 3) }
        assertArrayEquals(byteArrayOf(1, 2, 3), RemoteImageCache(dir).get("https://a.com/x.png", fetch))
        // A new cache on the same folder is the next launch.
        assertArrayEquals(byteArrayOf(1, 2, 3), RemoteImageCache(dir).get("https://a.com/x.png", fetch))
        assertEquals(1, fetches)
    }

    @Test fun aFailedFetchIsNotStoredSoItIsTriedAgain() {
        val dir = tmp.newFolder("image-cache")
        var fetches = 0
        assertNull(RemoteImageCache(dir).get("https://a.com/x.png") { fetches++; null })
        assertNull(RemoteImageCache(dir).get("https://a.com/x.png") { fetches++; null })
        assertEquals(2, fetches)
    }

    @Test fun pastTheCapTheLeastRecentlyUsedGo() {
        val dir = tmp.newFolder("image-cache")
        val cache = RemoteImageCache(dir, maxBytes = 10)
        cache.get("https://a.com/old.png") { ByteArray(6) }
        dir.listFiles()!!.forEach { it.setLastModified(1_000) }
        cache.get("https://a.com/new.png") { ByteArray(6) }
        var refetched = false
        cache.get("https://a.com/old.png") { refetched = true; ByteArray(6) }
        assertEquals(true, refetched)
    }
}
