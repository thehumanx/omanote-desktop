package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.ui.update.ReleaseAsset
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class DownloaderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val bytes = ByteArray(4096) { (it % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @After fun stop() = server.shutdown()

    private fun download(body: ByteArray, asset: (String) -> ReleaseAsset) = runBlocking {
        server.enqueue(MockResponse().setBody(Buffer().write(body)))
        server.start()
        downloadVerified(OkHttpClient(), asset(server.url("/f").toString()), tmp.root) {}
    }

    @Test fun keepsAFileThatMatches() {
        val file = download(bytes) { ReleaseAsset(it, bytes.size.toLong(), sha) }
        assertArrayEquals(bytes, file!!.readBytes())
    }

    @Test fun dropsATruncatedDownload() {
        assertNull(download(bytes.copyOf(1000)) { ReleaseAsset(it, bytes.size.toLong(), sha) })
        assertEquals(0, tmp.root.listFiles()!!.size)
    }

    @Test fun stopsReadingPastTheExpectedSize() {
        assertNull(download(bytes + bytes) { ReleaseAsset(it, bytes.size.toLong(), sha) })
        assertEquals(0, tmp.root.listFiles()!!.size)
    }

    @Test fun reHashingCatchesAFileChangedOnDisk() {
        val file = download(bytes) { ReleaseAsset(it, bytes.size.toLong(), sha) }!!
        val asset = ReleaseAsset("u", bytes.size.toLong(), sha)
        org.junit.Assert.assertTrue(fileMatches(file, asset))
        file.writeBytes(bytes.copyOf().also { it[0] = 99 })
        org.junit.Assert.assertFalse(fileMatches(file, asset))
    }

    @Test fun dropsAWrongChecksum() {
        assertNull(download(bytes) { ReleaseAsset(it, bytes.size.toLong(), "0".repeat(64)) })
        assertEquals(0, tmp.root.listFiles()!!.size)
    }
}
