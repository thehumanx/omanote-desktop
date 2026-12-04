package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.ui.update.UpdateState
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val server = MockWebServer()
    private val http = OkHttpClient()

    @After fun stop() = server.shutdown()

    private fun serve(json: String?, sig: String?, code: Int = 200) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                code != 200 -> MockResponse().setResponseCode(code)
                request.path!!.endsWith("latest.json") && json != null -> MockResponse().setBody(json)
                request.path!!.endsWith("latest.json.sig") && sig != null -> MockResponse().setBody(sig)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    private fun check(current: String = "1.0.0", platform: String = "linux-appimage") = runBlocking {
        UpdateChecker(http, server.url("/download/").toString(), UpdateTestKeys.raw(UpdateTestKeys.pair), current, platform).check()
    }

    private fun signed(version: String, platform: String = "linux-appimage"): Pair<String, String> {
        val json = UpdateTestKeys.manifest(version, mapOf(platform to Triple("https://example.test/f", 10L, "00")))
        return json to UpdateTestKeys.sign(json.toByteArray())
    }

    @Test fun noReleaseYetIsQuiet() {
        serve(null, null)
        assertEquals(UpdateState.Idle, check())
    }

    @Test fun aRateLimitIsQuiet() {
        serve(null, null, code = 403)
        assertEquals(UpdateState.Idle, check())
    }

    @Test fun noConnectionIsQuiet() {
        val checker = UpdateChecker(http, "http://127.0.0.1:1/download/", UpdateTestKeys.raw(UpdateTestKeys.pair), "1.0.0", "linux-appimage")
        assertEquals(UpdateState.Idle, runBlocking { checker.check() })
    }

    @Test fun theSameVersionIsNotOffered() {
        val (json, sig) = signed("1.0.0")
        serve(json, sig)
        assertEquals(UpdateState.Idle, check())
    }

    @Test fun aNewerVersionForThisPlatformIsOffered() {
        val (json, sig) = signed("1.0.1")
        serve(json, sig)
        val state = check()
        assertTrue(state is UpdateState.Available)
        assertEquals("1.0.1", (state as UpdateState.Available).release.version)
    }

    @Test fun aNewerVersionWithoutThisPlatformIsNotOffered() {
        val (json, sig) = signed("1.0.1", platform = "windows-x64")
        serve(json, sig)
        assertEquals(UpdateState.Idle, check())
    }

    @Test fun aBadSignatureIsNotOffered() {
        val (json, _) = signed("1.0.1")
        serve(json, UpdateTestKeys.sign(json.toByteArray(), UpdateTestKeys.other))
        assertEquals(UpdateState.Idle, check())
    }
}
