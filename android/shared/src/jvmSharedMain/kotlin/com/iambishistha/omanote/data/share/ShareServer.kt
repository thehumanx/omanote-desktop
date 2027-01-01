package com.iambishistha.omanote.data.share

import com.iambishistha.omanote.domain.share.PageShare
import com.iambishistha.omanote.domain.share.ShareCrypto
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.util.Base64

/** One request to the share server, so tests can stand in for it. Throws [IOException] when it can't be reached. */
fun interface ShareHttp {
    /** [path] starts after the server's address: "/share/…". */
    suspend fun send(method: String, path: String, secret: String?, body: ByteArray?): Reply

    class Reply(val status: Int, val body: String = "")
}

/** Why a link couldn't be made or updated. */
sealed class ShareTrouble(message: String) : Exception(message) {
    class Offline : ShareTrouble("The share server can't be reached")
    /** Too many new links from here in a minute, or the server is busy. */
    class Busy : ShareTrouble("The share server asked to wait")
    /** New links are switched off for now. */
    class Closed : ShareTrouble("New links are off")
    /** Stopped from another device, ended, or taken down. */
    class Gone : ShareTrouble("Not shared any more")
    /** One picture is over the limit: the one after the heading [under]. */
    class PictureTooBig(val under: String?, val bytes: Long) : ShareTrouble("A picture is too big to share")
    class PageTooBig : ShareTrouble("The page is too big to share")
    class Refused(val status: Int) : ShareTrouble("The share server refused ($status)")
}

const val MAX_SHARED_PICTURE = 10L * 1024 * 1024
const val MAX_SHARED_PAGE = 20L * 1024 * 1024

/** A sealed page, ready to go: [pictures] by name, asked for only when the server hasn't got them. */
class SealedPage(val title: String, val icon: String, val asOf: Long, val print: String, val endsAt: Long?, val data: ByteArray, val pictures: Map<String, () -> ByteArray>)

/** The few requests a shared page needs (workers/share). */
class ShareServer(private val http: ShareHttp) {
    suspend fun make(share: PageShare) {
        val body = buildJsonObject { put("id", share.id); put("ownerHash", ShareCrypto.hashOf(share.secret)) }
        val reply = send("POST", "/share", null, body.toString().toByteArray())
        if (reply.status !in 200..201) throw trouble(reply)
    }

    /** Sends the pictures the server hasn't got, then the page. False: it has a newer one, which stays. */
    suspend fun put(share: PageShare, page: SealedPage): Boolean {
        val body = buildJsonObject {
            put("title", page.title); put("icon", page.icon); put("asOf", page.asOf); put("print", page.print)
            put("endsAt", page.endsAt?.let(::JsonPrimitive) ?: JsonNull)
            put("pictures", JsonArray(page.pictures.keys.map(::JsonPrimitive)))
            put("data", Base64.getEncoder().encodeToString(page.data))
        }.toString().toByteArray()
        // Again when another device's update cleared a picture in between.
        repeat(4) {
            val reply = send("PUT", "/share/${share.id}", share.secret, body)
            val missing = if (reply.status == 409) (json(reply)?.get("missing") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } else null
            when {
                reply.status == 200 -> return true
                missing != null -> {
                    val slots = Semaphore(4)
                    coroutineScope {
                        for (name in missing) launch {
                            slots.withPermit {
                                val picture = page.pictures[name] ?: throw ShareTrouble.Refused(reply.status)
                                val sent = send("PUT", "/share/${share.id}/picture/$name", share.secret, picture())
                                if (sent.status != 204) throw trouble(sent)
                            }
                        }
                    }
                }
                reply.status == 409 -> return false
                else -> throw trouble(reply)
            }
        }
        throw ShareTrouble.Busy()
    }

    class Copy(val asOf: Long, val print: String?)

    /** Says a device still wants it, and asks which copy the server has. */
    suspend fun seen(share: PageShare): Copy {
        val reply = send("POST", "/share/${share.id}/seen", share.secret, null)
        if (reply.status != 200) throw trouble(reply)
        val copy = json(reply)
        return Copy((copy?.get("asOf") as? JsonPrimitive)?.longOrNull ?: 0, (copy?.get("print") as? JsonPrimitive)?.content)
    }

    /** Returns once nobody can open it. */
    suspend fun stop(id: String, secret: String) {
        val reply = send("DELETE", "/share/$id", secret, null)
        if (reply.status != 204) throw trouble(reply)
    }

    private suspend fun send(method: String, path: String, secret: String?, body: ByteArray?): ShareHttp.Reply =
        try { http.send(method, path, secret, body) } catch (_: IOException) { throw ShareTrouble.Offline() }

    private fun json(reply: ShareHttp.Reply): JsonObject? = runCatching { Json.parseToJsonElement(reply.body) as? JsonObject }.getOrNull()

    private fun trouble(reply: ShareHttp.Reply): ShareTrouble = when (reply.status) {
        404 -> ShareTrouble.Gone()
        413 -> ShareTrouble.PageTooBig()
        429 -> ShareTrouble.Busy()
        503 -> if (json(reply)?.containsKey("off") == true) ShareTrouble.Closed() else ShareTrouble.Busy()
        in 500..599 -> ShareTrouble.Busy()
        else -> ShareTrouble.Refused(reply.status)
    }
}
