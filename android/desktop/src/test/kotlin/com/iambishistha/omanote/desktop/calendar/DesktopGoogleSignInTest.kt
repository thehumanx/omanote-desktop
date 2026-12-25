package com.iambishistha.omanote.desktop.calendar

import com.iambishistha.omanote.data.calendar.CalendarTrouble
import com.iambishistha.omanote.system.calendar.CALENDAR_SCOPE
import com.iambishistha.omanote.system.calendar.SignInResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URLDecoder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64

class DesktopGoogleSignInTest {
    @get:org.junit.Rule val folder = TemporaryFolder()
    private val server = MockWebServer().apply { start() }
    private val http = OkHttpClient()
    private val file by lazy { File(folder.root, "google-sign-in") }
    private var opened = mapOf<String, String>()
    private val pages = mutableListOf<Int>()
    private var time = 0L

    @After fun close() = server.shutdown()

    private fun fields(s: String) = s.split("&").associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
    private fun visit(query: String) { http.newCall(Request.Builder().url(opened.getValue("redirect_uri") + "/?" + query).build()).execute().use { pages += it.code } }

    /** The person's browser: Google sends it back to omanote with [answer]. */
    private fun signIn(client: GoogleClient? = GoogleClient("id-1", "s-1"), answer: (Map<String, String>) -> List<String>) = DesktopGoogleSignIn(
        file, client, http, openBrowser = { url -> opened = fields(url.substringAfter("?")); Thread { answer(opened).forEach(::visit) }.start() },
        tokenAt = server.url("/token").toString(), now = { time },
    )
    private val yes = { q: Map<String, String> -> listOf("state=${q["state"]}&code=c-1") }
    private fun reply(body: String, status: Int = 200) = server.enqueue(MockResponse().setResponseCode(status).setBody(body))
    private fun granted(scope: String = CALENDAR_SCOPE) = reply("""{"access_token":"a-1","expires_in":3600,"refresh_token":"r-1","scope":"$scope"}""")

    @Test fun signingInKeepsThePermissionToThisUserOnly() = runBlocking {
        granted(); val s = signIn(answer = yes)
        assertEquals(SignInResult.DONE, s.signIn())
        val sent = fields(server.takeRequest().body.readUtf8())
        assertEquals("c-1", sent["code"]); assertEquals(opened["redirect_uri"], sent["redirect_uri"])
        assertTrue(opened.getValue("redirect_uri").startsWith("http://127.0.0.1:"))
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(sent.getValue("code_verifier").toByteArray()))
        assertEquals(challenge, opened["code_challenge"])
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        assertEquals("a-1", s.token()); assertEquals("no second request", 1, server.requestCount)
        time = 3_600_000; reply("""{"access_token":"a-2","expires_in":3600}"""); assertEquals("a-2", s.token())
        assertEquals("r-1", fields(server.takeRequest().body.readUtf8())["refresh_token"])
        s.forget(); assertFalse(file.exists())
        try { s.token(); fail() } catch (_: CalendarTrouble.SignInNeeded) { }
    }

    /** Another program on this computer, or a stale tab, can't answer for Google. */
    @Test fun anAnswerThatIsNotToThisRequestIsTurnedAway() = runBlocking {
        granted(); val s = signIn { q -> listOf("state=wrong&code=evil", "code=evil", "state=${q["state"]}&code=c-1") }
        assertEquals(SignInResult.DONE, s.signIn())
        assertEquals("c-1", fields(server.takeRequest().body.readUtf8())["code"])
    }

    @Test fun sayingNoOrLeavingOutTheCalendarKeepsNothing() = runBlocking {
        assertEquals(SignInResult.CANCELLED, signIn { listOf("state=${it["state"]}&error=access_denied") }.signIn())
        granted(scope = "openid"); assertEquals(SignInResult.NOT_ALLOWED, signIn(answer = yes).signIn())
        reply("{}", 500); assertEquals(SignInResult.FAILED, signIn(answer = yes).signIn())
        assertFalse(file.exists())
        assertFalse(signIn(client = null, answer = yes).available)
    }

    @Test fun onlyAWithdrawnPermissionAsksToSignInAgain() = runBlocking {
        file.writeText("r-1"); val s = signIn(answer = yes)
        reply("busy", 503); try { s.token(); fail() } catch (_: CalendarTrouble.Offline) { }
        reply("""{"error":"invalid_grant"}""", 400); try { s.token(); fail() } catch (_: CalendarTrouble.SignInNeeded) { }
        assertTrue(file.exists())
    }
}
