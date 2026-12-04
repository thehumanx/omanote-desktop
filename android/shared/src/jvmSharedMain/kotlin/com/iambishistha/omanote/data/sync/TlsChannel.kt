package com.iambishistha.omanote.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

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
        val socket = context(identity, PinnedTrust(accepts)).serverSocketFactory.createServerSocket() as SSLServerSocket
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(port))
        socket.needClientAuth = true
        socket.enabledProtocols = protocols(socket.supportedProtocols)
        TlsServer(socket, handshakeTimeoutMs)
    }

    /** Connects to a paired device, accepting only the certificate [expectCertSha256]. */
    suspend fun connect(identity: DeviceIdentity, host: String, port: Int, expectCertSha256: String): FrameChannel = withContext(Dispatchers.IO) {
        val socket = context(identity, PinnedTrust { it == expectCertSha256 }).socketFactory.createSocket() as SSLSocket
        try {
            socket.connect(InetSocketAddress(host, port), 5_000)
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            socket.enabledProtocols = protocols(socket.supportedProtocols)
            socket.startHandshake()
            // After the handshake a quiet line is the session's to judge (it pings while live).
            socket.soTimeout = 0
            TlsFrameChannel(socket)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun context(identity: DeviceIdentity, trust: X509TrustManager) =
        SSLContext.getInstance("TLS").apply { init(arrayOf(identity.keyManager), arrayOf(trust), SecureRandom()) }

    /** TLS 1.3, or 1.2 where the platform has no 1.3 (Android before 10). */
    private fun protocols(supported: Array<String>): Array<String> =
        if ("TLSv1.3" in supported) arrayOf("TLSv1.3") else arrayOf("TLSv1.2")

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

class TlsServer internal constructor(private val socket: SSLServerSocket, private val handshakeTimeoutMs: Int) : SyncListener {
    override val port: Int get() = socket.localPort

    /**
     * The next device to connect. The handshake happens in [Incoming.open], so one that connects and
     * stays silent can't hold up the next; it fails after the handshake timeout, as does one that
     * isn't paired.
     */
    override suspend fun accept(): Incoming {
        val client = withContext(Dispatchers.IO) { socket.accept() as SSLSocket }
        return Incoming {
            withContext(Dispatchers.IO) {
                try {
                    client.soTimeout = handshakeTimeoutMs
                    client.startHandshake()
                    client.soTimeout = 0
                    val sha = sha256Hex(client.session.peerCertificates.first().encoded)
                    TlsFrameChannel(client) to sha
                } catch (e: Exception) {
                    runCatching { client.close() }
                    throw e
                }
            }
        }
    }

    override fun close() = runCatching { socket.close() }.let { }
}

/** Length-prefixed frames over a TLS socket. */
class TlsFrameChannel internal constructor(private val socket: SSLSocket) : FrameChannel {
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
            if (socket.isClosed) null else throw e
        }
    }

    override fun close() { runCatching { socket.close() } }
}
