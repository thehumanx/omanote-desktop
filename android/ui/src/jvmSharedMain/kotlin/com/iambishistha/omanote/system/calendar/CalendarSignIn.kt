package com.iambishistha.omanote.system.calendar

import com.iambishistha.omanote.data.calendar.CalendarAuth
import com.iambishistha.omanote.data.calendar.CalendarHttp
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** How asking the person to sign in to Google went. */
enum class SignInResult { DONE, CANCELLED, /** Signed in, but without letting omanote use the calendar. */ NOT_ALLOWED, FAILED }

/** Google's own sign-in, as each platform does it: a sheet on the phone, the browser on a computer. */
interface CalendarSignIn : CalendarAuth {
    /** False when this build can't sign in (a desktop built without Google's client id). */
    val available: Boolean

    /** Asks the person; returns when they've answered. Cancelling the coroutine stops waiting. */
    suspend fun signIn(): SignInResult
}

const val CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar"

/** Calendar requests over OkHttp. Nothing is logged. */
class OkHttpCalendar(client: OkHttpClient) : CalendarHttp {
    private val client = client.newBuilder().callTimeout(30, TimeUnit.SECONDS).followRedirects(false).build()

    override suspend fun send(method: String, url: String, body: String?, token: String): CalendarHttp.Reply {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token")
            .method(method, body?.toRequestBody(JSON) ?: if (method == "POST" || method == "PATCH") ByteArray(0).toRequestBody() else null).build()
        return client.newCall(request).await().use { CalendarHttp.Reply(it.code, it.body?.string().orEmpty(), it.header("Retry-After")?.toLongOrNull()) }
    }

    private companion object { val JSON = "application/json; charset=utf-8".toMediaType() }
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) { if (cont.isActive) cont.resume(response) else response.close() }
    })
}
