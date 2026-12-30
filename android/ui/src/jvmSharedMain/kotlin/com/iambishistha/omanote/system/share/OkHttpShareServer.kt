package com.iambishistha.omanote.system.share

import com.iambishistha.omanote.data.share.ShareHttp
import com.iambishistha.omanote.system.calendar.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** omanote's share server (workers/share): the one place a page goes, sealed, and only when someone shares it. */
class OkHttpShareServer(client: OkHttpClient, private val address: String = shareServerAddress(System.getenv("OMANOTE_SHARE_SERVER"))) : ShareHttp {
    private val client = client.newBuilder().followRedirects(false).writeTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun send(method: String, path: String, secret: String?, body: ByteArray?): ShareHttp.Reply = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(address + path).method(method, body?.toRequestBody(BYTES) ?: if (method == "POST") ByteArray(0).toRequestBody() else null)
        if (secret != null) request.header("Authorization", "Bearer $secret")
        client.newCall(request.build()).await().use { ShareHttp.Reply(it.code, it.body?.string().orEmpty()) }
    }

    private companion object { val BYTES = "application/octet-stream".toMediaType() }
}

/** The real server, or one running on this computer while omanote is being worked on. Never anywhere else. */
internal fun shareServerAddress(asked: String?): String =
    asked?.takeIf { Regex("http://127\\.0\\.0\\.1:\\d{1,5}").matches(it) } ?: "https://omanote-share.iambishistha.workers.dev"
