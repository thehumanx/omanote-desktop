package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64

/** What the pairing QR code holds (spec §7). */
@Serializable
data class PairOffer(
    val v: Int = 1,
    val deviceId: String,
    val name: String,
    val certSha256: String,
    val host: String,
    val port: Int,
    /** One-time code, valid for [PAIR_CODE_VALID_MS]. */
    val code: String,
)

/** How long a pairing code works after it's shown. */
const val PAIR_CODE_VALID_MS = 5 * 60_000L

/** Wrong codes allowed before a shown code stops working. */
const val MAX_PAIR_ATTEMPTS = 10

private const val QR_PREFIX = "omanote-pair:"
private val PairJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; classDiscriminator = "t" }

fun PairOffer.toQrText(): String = QR_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(PairJson.encodeToString(PairOffer.serializer(), this).toByteArray())

/** A scanned code, or null when it isn't an omanote pairing code. */
fun parsePairOffer(text: String): PairOffer? {
    if (!text.startsWith(QR_PREFIX)) return null
    return runCatching { PairJson.decodeFromString(PairOffer.serializer(), Base64.getUrlDecoder().decode(text.removePrefix(QR_PREFIX)).decodeToString()) }.getOrNull()
}

sealed interface PairResult {
    data class Paired(val peerName: String) : PairResult
    /** Wrong or expired code. */
    data object Refused : PairResult
    data class Failed(val reason: String) : PairResult
}

@Serializable
private sealed interface PairMsg {
    @Serializable @SerialName("hello") data class Hello(val code: String, val deviceId: String, val name: String) : PairMsg
    @Serializable @SerialName("welcome") data class Welcome(val deviceId: String, val name: String) : PairMsg
    @Serializable @SerialName("refused") data object Refused : PairMsg
}

private fun PairMsg.encode() = PairJson.encodeToString(PairMsg.serializer(), this).toByteArray()
private fun decodePair(frame: ByteArray) = PairJson.decodeFromString(PairMsg.serializer(), frame.decodeToString())

/**
 * Pairs this device with another (spec §7). One side shows [offer]'s QR code and waits; the other
 * scans it and [accept]s, connecting only to the certificate in the code and proving it saw the
 * code. Both then store each other's certificate; from then on only those certificates sync.
 */
class Pairing(private val db: OmanoteDb, private val repos: Repositories, private val identity: DeviceIdentity, private val clock: () -> Long, private val answerMs: Long = 10_000) {
    /** An offer being shown: [awaitPaired] waits for the device that scans it. */
    inner class Open internal constructor(val offer: PairOffer, private val server: TlsServer, private val shownAt: Long) {
        /**
         * Waits for the device that scans the code. A wrong code (or a stranger on the Wi-Fi) is
         * turned away and waiting goes on, up to [MAX_PAIR_ATTEMPTS] tries, until the code expires
         * or [close] ends it.
         */
        suspend fun awaitPaired(): PairResult {
            var attempts = 0
            while (true) {
                val incoming = runCatching { server.accept() }.getOrElse { return PairResult.Failed(it.message ?: "Stopped") }
                val (channel, sha) = runCatching { incoming.open() }.getOrNull() ?: continue
                try {
                    val hello = channel.receiveSoon()?.let(::decodePair) as? PairMsg.Hello ?: continue
                    if (clock() - shownAt > PAIR_CODE_VALID_MS) {
                        channel.send(PairMsg.Refused.encode())
                        return PairResult.Refused
                    }
                    if (hello.code != offer.code) {
                        channel.send(PairMsg.Refused.encode())
                        if (++attempts >= MAX_PAIR_ATTEMPTS) return PairResult.Refused
                        continue
                    }
                    db.sync().upsertPeer(PeerEntity(hello.deviceId, hello.name, sha, (channel as TlsFrameChannel).peerCertificateDer, pairedAt = clock()))
                    channel.send(PairMsg.Welcome(repos.sync.deviceId(), repos.sync.deviceName()).encode())
                    return PairResult.Paired(hello.name)
                } catch (e: Exception) {
                    continue
                } finally {
                    channel.close()
                }
            }
        }

        /** Stops waiting and closes the listener (the sheet was closed). */
        fun close() = server.close()
    }

    /** Starts listening on this device's address [host] ([port] 0: any free port) and returns the code to show. */
    suspend fun offer(host: String, port: Int = 0): Open {
        val server = TlsChannel.listenForPairing(identity, port)
        val offer = PairOffer(deviceId = repos.sync.deviceId(), name = repos.sync.deviceName(), certSha256 = identity.certSha256, host = host, port = server.port, code = newCode())
        return Open(offer, server, clock())
    }

    /** Pairs with the device whose code was scanned. */
    suspend fun accept(offer: PairOffer): PairResult {
        val channel = runCatching { TlsChannel.connect(identity, offer.host, offer.port, offer.certSha256) }
            .getOrElse { return PairResult.Failed("Couldn't reach ${offer.name}. Are both on the same Wi-Fi?") }
        try {
            channel.send(PairMsg.Hello(offer.code, repos.sync.deviceId(), repos.sync.deviceName()).encode())
            return when (val reply = channel.receiveSoon()?.let(::decodePair)) {
                is PairMsg.Welcome -> {
                    db.sync().upsertPeer(PeerEntity(offer.deviceId, reply.name, offer.certSha256, (channel as TlsFrameChannel).peerCertificateDer, pairedAt = clock()))
                    PairResult.Paired(reply.name)
                }
                PairMsg.Refused -> PairResult.Refused
                else -> PairResult.Refused
            }
        } catch (e: Exception) {
            return PairResult.Failed(e.message ?: "Pairing failed")
        } finally {
            channel.close()
        }
    }

    /** The next frame, or null when the other device says nothing for [answerMs]: one that goes quiet can't hold up pairing. */
    private suspend fun FrameChannel.receiveSoon(): ByteArray? = coroutineScope {
        // A read waits on the socket, so only closing it ends the wait.
        val limit = launch { delay(answerMs); close() }
        try { receive() } finally { limit.cancel() }
    }

    private fun newCode(): String {
        // Base32 without 0, 1, I and O, which read alike.
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        return (1..8).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }
}
