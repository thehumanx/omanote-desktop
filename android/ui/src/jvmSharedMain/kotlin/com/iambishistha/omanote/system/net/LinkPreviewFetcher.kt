package com.iambishistha.omanote.system.net

import com.iambishistha.omanote.domain.FetchTimeout
import com.iambishistha.omanote.domain.FetchedDocument
import com.iambishistha.omanote.domain.SafeFetch
import com.iambishistha.omanote.domain.isAllowedPreviewTarget
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.Response
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** The worker's limits (workers/link-preview): five redirects, and pages read up to 5 MB. */
private const val MAX_REDIRECTS = 5
private const val MAX_HTML_BYTES = 5 * 1024 * 1024

/**
 * The phone's SafeFetch (guardedFetch on the web): redirects are followed by hand so every hop
 * is checked against the URL guard, and bodies are read only up to the size limit.
 */
class OkHttpSafeFetch(
    client: OkHttpClient,
    private val allow: (String) -> Boolean = ::isAllowedPreviewTarget,
    dns: Dns = PublicOnlyDns(),
) : SafeFetch {
    private val http = client.newBuilder()
        .dns(dns)
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    override suspend fun fetch(url: String, headers: Map<String, String>): FetchedDocument {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            if (!allow(current)) throw IOException("URL host is not allowed")
            val request = Request.Builder().url(current).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
            val result = try {
                execute(request)
            } catch (e: InterruptedIOException) {
                throw FetchTimeout()
            }
            when (result) {
                is Hop.Redirect -> current = result.to
                is Hop.Done -> return result.document
            }
        }
        throw IOException("Too many redirects")
    }

    private sealed interface Hop {
        data class Redirect(val to: String) : Hop
        data class Done(val document: FetchedDocument) : Hop
    }

    /**
     * The whole exchange, body included, runs in OkHttp's callback; cancelling the coroutine (the
     * 8-second limit) cancels the call, which stops even a body that is still arriving.
     */
    private suspend fun execute(request: Request): Hop = suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val hop = runCatching { read(response) }
                if (cont.isActive) cont.resumeWith(hop)
            }
        })
    }

    private fun read(response: Response): Hop = response.use { response ->
        if (response.isRedirect) {
            val location = response.header("location") ?: throw IOException("redirect without location")
            return Hop.Redirect(response.request.url.resolve(location)?.toString() ?: throw IOException("bad redirect"))
        }
        val body = response.body?.byteStream()?.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_HTML_BYTES) throw IOException("Response body too large")
            }
            out.toString(Charsets.UTF_8.name())
        }.orEmpty()
        Hop.Done(FetchedDocument(response.code, response.request.url.toString(), response.header("content-type").orEmpty(), body, response.headers.toMap()))
    }
}
