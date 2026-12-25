package com.iambishistha.omanote.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/**
 * The encrypted connection between paired devices (spec §8): TLS with both sides' certificates,
 * each pinned to the one stored at pairing. No certificate authority is involved, and a device
 * that isn't paired can't finish the handshake.
 */
object TlsChannel {
    /** Waits for paired devices on [port] (0: any free port). [trusted]: the paired certificates' SHA-256s. */
    suspend fun listen(identity: DeviceIdentity, trusted: () -> Set<String>, port: Int = 0, handshakeTimeoutMs: Int = HANDSHAKE_TIMEOUT_MS): TlsServer =
        listen(identity, port, handshakeTimeoutMs) { sha -> sha in trusted() }

    /**
     * For pairing only: any device can finish the handshake (it isn't known yet); the pairing code
     * it must send next is what lets it in, and the connecting device pins this one from the QR code.
     */
    suspend fun listenForPairing(identity: DeviceIdentity, port: Int = 0): TlsServer = listen(identity, port, HANDSHAKE_TIMEOUT_MS) { true }

    /** How long a connecting device has to finish the handshake (a silent one is dropped). */
    const val HANDSHAKE_TIMEOUT_MS = 10_000

    private suspend fun listen(identity: DeviceIdentity, port: Int, handshakeTimeoutMs: Int, accepts: (String) -> Boolean): TlsServer = withContext(Dispatchers.IO) {
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(port))
        val context = context(identity, PinnedTrust(accepts))
        TlsServer(socket, handshakeTimeoutMs) { plain ->
            context.over(plain).apply { useClientMode = false; needClientAuth = true }
        }
    }

    /** Connects to a paired device, accepting only the certificate [expectCertSha256]. */
    suspend fun connect(identity: DeviceIdentity, host: String, port: Int, expectCertSha256: String): FrameChannel = withContext(Dispatchers.IO) {
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(host, port), 5_000)
            plain.soTimeout = HANDSHAKE_TIMEOUT_MS
            val socket = context(identity, PinnedTrust { it == expectCertSha256 }).over(plain)
            socket.startHandshake()
            // After the handshake a quiet line is the session's to judge (it pings while live).
            plain.soTimeout = 0
            TlsFrameChannel(socket, plain)
        } catch (e: Exception) {
            runCatching { plain.close() }
            throw e
        }
    }

    private fun context(identity: DeviceIdentity, trust: X509TrustManager) =
        SSLContext.getInstance("TLS").apply { init(arrayOf(identity.keyManager), arrayOf(trust), SecureRandom()) }

    /**
     * TLS over [plain], which the caller keeps: closing a TLS socket waits for a write that's stuck,
     * and only closing the one underneath ends that write.
     */
    private fun SSLContext.over(plain: Socket): SSLSocket =
        (socketFactory.createSocket(plain, plain.inetAddress.hostAddress, plain.port, true) as SSLSocket).apply { enabledProtocols = protocols(supportedProtocols) }

    /**
     * TLS 1.3, and 1.2 for a device whose platform has no 1.3 (Android 8 and 9): the handshake
     * takes the newer one both have. Either way each side checks the other's pinned certificate.
     */
    private fun protocols(supported: Array<String>): Array<String> = arrayOf("TLSv1.3", "TLSv1.2").filter { it in supported }.toTypedArray()

    private class PinnedTrust(private val accepts: (String) -> Boolean) : X509TrustManager {
        private fun check(chain: Array<out X509Certificate>?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("No certificate")
            if (!accepts(sha256Hex(leaf.encoded))) throw CertificateException("Not a paired device")
        }
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}

/**
 * Where a connecting device's handshake waits. Its own few threads: anyone on the Wi-Fi can connect
 * and say nothing, and on the shared ones enough of them held up saving.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val handshakes = Dispatchers.IO.limitedParallelism(8)

class TlsServer internal constructor(private val socket: ServerSocket, private val handshakeTimeoutMs: Int, private val secure: (Socket) -> SSLSocket) : SyncListener {
    override val port: Int get() = socket.localPort

    /**
     * The next device to connect. The handshake happens in [Incoming.open], so one that connects and
     * stays silent can't hold up the next; it fails after the handshake timeout, as does one that
     * isn't paired.
     */
    override suspend fun accept(): Incoming {
        val plain = withContext(Dispatchers.IO) { socket.accept() }
        return Incoming {
            withContext(handshakes) {
                try {
                    plain.soTimeout = handshakeTimeoutMs
                    val client = secure(plain)
                    client.startHandshake()
                    plain.soTimeout = 0
                    val sha = sha256Hex(client.session.peerCertificates.first().encoded)
                    TlsFrameChannel(client, plain) to sha
                } catch (e: Exception) {
                    runCatching { plain.close() }
                    throw e
                }
            }
        }
    }

    override fun close() = runCatching { socket.close() }.let { }
}

/** Length-prefixed frames over a TLS socket. */
class TlsFrameChannel internal constructor(private val socket: SSLSocket, private val plain: Socket) : FrameChannel {
    private val input = DataInputStream(socket.inputStream.buffered())
    private val output = DataOutputStream(socket.outputStream.buffered())

    val protocol: String get() = socket.session.protocol

    /** The other device's certificate, as presented in the handshake. */
    val peerCertificateDer: ByteArray get() = socket.session.peerCertificates.first().encoded

    override suspend fun send(frame: ByteArray) = withContext(Dispatchers.IO) {
        require(frame.size <= MAX_FRAME_BYTES) { "Frame too large" }
        synchronized(output) {
            output.writeInt(frame.size)
            output.write(frame)
            output.flush()
        }
    }

    override suspend fun receive(): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val size = input.readInt()
            if (size < 0 || size > MAX_FRAME_BYTES) throw IOException("Bad frame size")
            ByteArray(size).also { input.readFully(it) }
        } catch (e: EOFException) {
            null
        } catch (e: IOException) {
            if (socket.isClosed || plain.isClosed) null else throw e
        }
    }

    /** Says goodbye when the line takes it; a line that's stuck (the Wi-Fi went) is cut after [GOODBYE_MS]. */
    override fun close() {
        if (plain.isClosed) return
        val goodbye = thread(isDaemon = true, name = "omanote-goodbye") { runCatching { socket.close() } }
        goodbye.join(GOODBYE_MS)
        runCatching { plain.close() }
    }

    private companion object { const val GOODBYE_MS = 1_000L }
}

/** The ports a device listens on: fixed, so it's found again where it was, and a firewall can let a phone in once. */
const val SYNC_PORT = 47231
const val PAIR_PORT = 47232

/** [block] on [port], or on any free port when that one is taken (a second copy of the app). */
suspend fun <T> onPort(port: Int, block: suspend (Int) -> T): T = try { block(port) } catch (e: java.net.BindException) { block(0) }

/**
 * Where paired devices connect. The same [port] after every start: an app that's killed never says it
 * left, and the other device goes on calling where it last was.
 */
suspend fun listenForSync(identity: DeviceIdentity, trusted: () -> Set<String>, port: Int = SYNC_PORT): TlsServer =
    onPort(port) { TlsChannel.listen(identity, trusted, it) }
