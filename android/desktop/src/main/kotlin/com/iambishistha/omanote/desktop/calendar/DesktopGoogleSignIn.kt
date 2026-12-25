package com.iambishistha.omanote.desktop.calendar

import com.iambishistha.omanote.data.calendar.CalendarTrouble
import com.iambishistha.omanote.system.calendar.CALENDAR_SCOPE
import com.iambishistha.omanote.system.calendar.CalendarSignIn
import com.iambishistha.omanote.system.calendar.SignInResult
import com.iambishistha.omanote.system.calendar.await
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Properties
import java.util.concurrent.TimeUnit

/** omanote as Google knows it on a computer. Google says a desktop app's "secret" isn't one. */
data class GoogleClient(val id: String, val secret: String) {
    companion object {
        /** Put in at build time (desktop/build.gradle.kts); null in a build made without it. */
        fun fromBuild(): GoogleClient? {
            val p = Properties()
            GoogleClient::class.java.getResourceAsStream("/google-client.properties")?.use(p::load)
            return p.getProperty("id")?.takeIf { it.isNotBlank() }?.let { GoogleClient(it, p.getProperty("secret").orEmpty()) }
        }
    }
}

/**
 * Signing in to Google in the person's own browser, which answers to an address only this computer
 * can reach (OAuth with PKCE). The sign-in is kept in [file], readable only by its owner: never
 * exported, synced or logged.
 */
class DesktopGoogleSignIn(
    private val file: File,
    private val google: GoogleClient?,
    client: OkHttpClient,
    private val openBrowser: (String) -> Unit,
    private val authorizeAt: String = "https://accounts.google.com/o/oauth2/v2/auth",
    private val tokenAt: String = "https://oauth2.googleapis.com/token",
    private val now: () -> Long = System::currentTimeMillis,
) : CalendarSignIn {
    private val client = client.newBuilder().callTimeout(30, TimeUnit.SECONDS).followRedirects(false).build()
    override val available get() = google != null
    private val turn = Mutex()
    private var access: String? = null
    private var accessUntil = 0L

    override suspend fun signIn(): SignInResult {
        val google = google ?: return SignInResult.FAILED
        val state = random(); val verifier = random()
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val answer = CompletableDeferred<Map<String, String>>()
        val server = withContext(Dispatchers.IO) { HttpServer.create(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 0), 0) }
        try {
            server.createContext("/") { exchange ->
                val query = exchange.requestURI.rawQuery.orEmpty().split("&").filter { "=" in it }.associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
                // Anything that isn't Google answering this very request (a stray tab, another program) is turned away.
                val ours = query["state"] == state && (query["code"] != null || query["error"] != null)
                val page = (if (!ours) "Nothing here." else if (query["code"] != null) SIGNED_IN else NOT_SIGNED_IN).toByteArray()
                exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                exchange.sendResponseHeaders(if (ours) 200 else 404, page.size.toLong())
                exchange.responseBody.use { it.write(page) }
                if (ours) answer.complete(query)
            }
            server.start()
            val redirect = "http://127.0.0.1:${server.address.port}"
            openBrowser(authorizeAt + "?" + listOf(
                "client_id" to google.id, "redirect_uri" to redirect, "response_type" to "code", "scope" to CALENDAR_SCOPE, "state" to state,
                "code_challenge" to challenge, "code_challenge_method" to "S256", "access_type" to "offline", "prompt" to "consent select_account",
            ).joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8").replace("+", "%20") })
            val query = withTimeoutOrNull(WAIT_MS) { answer.await() } ?: return SignInResult.CANCELLED
            val code = query["code"] ?: return SignInResult.CANCELLED
            val (status, reply) = try {
                ask("client_id" to google.id, "client_secret" to google.secret, "code" to code, "code_verifier" to verifier, "grant_type" to "authorization_code", "redirect_uri" to redirect)
            } catch (e: IOException) { return SignInResult.FAILED }
            val refresh = reply.text("refresh_token")
            if (status != 200 || refresh == null) return SignInResult.FAILED
            // Google lets people untick a permission and still sign in.
            if (CALENDAR_SCOPE !in reply.text("scope").orEmpty().split(" ")) return SignInResult.NOT_ALLOWED
            turn.withLock { withContext(Dispatchers.IO) { keep(refresh) }; remember(reply) }
            return SignInResult.DONE
        } finally {
            // Leaves the browser a moment to receive its page.
            Thread({ server.stop(1) }, "google-sign-in-close").apply { isDaemon = true }.start()
        }
    }

    override suspend fun token(renew: Boolean): String = turn.withLock {
        access?.takeIf { !renew && now() < accessUntil }?.let { return@withLock it }
        val google = google ?: throw CalendarTrouble.SignInNeeded()
        val refresh = withContext(Dispatchers.IO) { runCatching { file.readText().trim() }.getOrNull() }?.ifEmpty { null } ?: throw CalendarTrouble.SignInNeeded()
        val (status, reply) = try {
            ask("client_id" to google.id, "client_secret" to google.secret, "refresh_token" to refresh, "grant_type" to "refresh_token")
        } catch (e: IOException) { throw CalendarTrouble.Offline() }
        if (status == 200 && reply.text("access_token") != null) return@withLock remember(reply)
        if (reply.text("error") == "invalid_grant") throw CalendarTrouble.SignInNeeded()
        throw CalendarTrouble.Offline()
    }

    /** Only here: taking the permission back at Google would sign out the person's other devices too. */
    override suspend fun forget() = turn.withLock {
        access = null
        withContext(Dispatchers.IO) { Files.deleteIfExists(file.toPath()) }
        Unit
    }

    private fun remember(reply: JsonObject): String {
        val token = reply.text("access_token").orEmpty()
        access = token
        accessUntil = now() + ((reply.text("expires_in")?.toLongOrNull() ?: 3600) - 60) * 1000
        return token
    }

    private suspend fun ask(vararg fields: Pair<String, String>): Pair<Int, JsonObject> {
        val form = FormBody.Builder().apply { for ((k, v) in fields) if (v.isNotEmpty()) add(k, v) }.build()
        return client.newCall(Request.Builder().url(tokenAt).post(form).build()).await().use { r ->
            val text = withContext(Dispatchers.IO) { r.body?.string().orEmpty() }
            r.code to (runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: JsonObject(emptyMap()))
        }
    }

    /** Owner-only from the start, then moved into place, so it's never readable by others. */
    private fun keep(refresh: String) {
        val folder = file.absoluteFile.parentFile.apply { mkdirs() }.toPath()
        val posix = "posix" in folder.fileSystem.supportedFileAttributeViews()
        val tmp = if (posix) Files.createTempFile(folder, "google", ".tmp", PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))) else Files.createTempFile(folder, "google", ".tmp")
        Files.write(tmp, refresh.toByteArray())
        Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun random() = ByteArray(32).also(SecureRandom()::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
    private fun JsonObject.text(key: String) = runCatching { get(key)?.jsonPrimitive?.content }.getOrNull()

    private companion object {
        const val WAIT_MS = 5 * 60_000L
        private fun page(title: String, line: String) = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><title>omanote</title>" +
            "<body style='font:16px/1.5 system-ui,sans-serif;display:grid;place-items:center;min-height:90vh;margin:0;color-scheme:light dark'><main style='text-align:center'><h1 style='font:500 24px Georgia,serif'>$title</h1><p>$line</p></main>"
        val SIGNED_IN = page("You're signed in", "Close this tab and go back to omanote.")
        val NOT_SIGNED_IN = page("Not connected", "Close this tab. You can try again from omanote's settings.")
    }
}
