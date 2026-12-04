package com.iambishistha.omanote.system.net

import com.iambishistha.omanote.domain.isAllowedPreviewTarget
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okio.buffer
import java.io.IOException

/**
 * The HTTP client Coil loads remote pictures with: link preview images and site icons. It gets
 * the same guard as the preview fetch, so a page can't point the phone at the local network
 * (a router, a printer) through its og:image or favicon: every address, and every redirect, is
 * checked, and names that resolve to private addresses are refused.
 */
fun guardedImageClient(): OkHttpClient = OkHttpClient.Builder()
    .dns(PublicOnlyDns())
    // A page can name a huge or never-ending file as its picture: give up after a while, and
    // refuse anything over the cap (by its declared size, and by counting as it arrives).
    .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
    .addInterceptor(Interceptor { chain ->
        val url = chain.request().url.toString()
        if (!isAllowedPreviewTarget(url)) throw IOException("Image host is not allowed")
        chain.proceed(chain.request())
    })
    .addNetworkInterceptor(Interceptor { chain ->
        // Redirects arrive here too: each hop is checked.
        val url = chain.request().url.toString()
        if (!isAllowedPreviewTarget(url)) throw IOException("Image host is not allowed")
        val response = chain.proceed(chain.request())
        val body = response.body ?: return@Interceptor response
        if (body.contentLength() > MAX_REMOTE_IMAGE_BYTES) {
            response.close()
            throw IOException("Image is too large")
        }
        response.newBuilder().body(cappedBody(body, MAX_REMOTE_IMAGE_BYTES)).build()
    })
    .build()

/** The most a preview picture or site icon may weigh. */
const val MAX_REMOTE_IMAGE_BYTES = 5L * 1024 * 1024

/** [body], failing once more than [max] bytes have been read (a size the server didn't declare). */
internal fun cappedBody(body: okhttp3.ResponseBody, max: Long): okhttp3.ResponseBody {
    val source = object : okio.ForwardingSource(body.source()) {
        var total = 0L
        override fun read(sink: okio.Buffer, byteCount: Long): Long {
            val n = super.read(sink, byteCount)
            if (n > 0) {
                total += n
                if (total > max) throw IOException("Image is too large")
            }
            return n
        }
    }
    return object : okhttp3.ResponseBody() {
        override fun contentType() = body.contentType()
        override fun contentLength() = body.contentLength()
        override fun source(): okio.BufferedSource = source.buffer()
        override fun close() = body.close()
    }
}
