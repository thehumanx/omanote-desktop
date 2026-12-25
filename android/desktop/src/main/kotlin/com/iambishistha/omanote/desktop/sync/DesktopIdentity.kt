package com.iambishistha.omanote.desktop.sync

import com.iambishistha.omanote.data.sync.DeviceIdentity
import com.iambishistha.omanote.data.sync.sha256Hex
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.X509KeyManager

/**
 * The desktop's sync key (spec "Sync key"): EC P-256 with a self-signed certificate, kept in a
 * PKCS12 file only this user can read. (The OS keychain is a later step.) The file's permissions
 * are what protect it; the store's password is fixed.
 */
class DesktopIdentity private constructor(key: PrivateKey, cert: X509Certificate) : DeviceIdentity {
    override val certificateDer: ByteArray = cert.encoded
    override val certSha256: String = sha256Hex(cert.encoded)
    override val keyManager: X509KeyManager = run {
        val store = KeyStore.getInstance("PKCS12").apply { load(null, null); setKeyEntry(ALIAS, key, PASSWORD, arrayOf(cert)) }
        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, PASSWORD) }.keyManagers.first() as X509KeyManager
    }

    companion object {
        private const val ALIAS = "omanote-sync"
        private val PASSWORD = "omanote".toCharArray()
        private val OWNER_ONLY = PosixFilePermissions.fromString("rw-------")

        /** The key in [file], made the first time ([deviceId] names the certificate). */
        fun loadOrCreate(file: File, deviceId: String): DesktopIdentity = loadOrCreate(file.toPath(), deviceId)

        internal fun loadOrCreate(file: Path, deviceId: String): DesktopIdentity {
            if (Files.exists(file)) {
                val store = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(file).use { load(it, PASSWORD) } }
                val key = store.getKey(ALIAS, PASSWORD) as PrivateKey
                // An older copy left readable by others is tightened again.
                runCatching { Files.setPosixFilePermissions(file, OWNER_ONLY) }
                return DesktopIdentity(key, store.getCertificate(ALIAS) as X509Certificate)
            }
            val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val name = X500Name("CN=$deviceId")
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 30L * 365 * 86_400_000L), name, keys.public)
                .build(JcaContentSignerBuilder("SHA256withECDSA").build(keys.private))
            val cert = JcaX509CertificateConverter().getCertificate(holder)
            val store = KeyStore.getInstance("PKCS12").apply { load(null, null); setKeyEntry(ALIAS, keys.private, PASSWORD, arrayOf(cert)) }
            Files.createDirectories(file.parent)
            // Written owner-only from the start, then moved into place, so the key is never readable by others.
            // Windows has no such permissions (asking for them throws): there, the user's own AppData folder keeps others out.
            val posix = "posix" in file.fileSystem.supportedFileAttributeViews()
            val tmp = if (posix) Files.createTempFile(file.parent, "sync-key", ".tmp", PosixFilePermissions.asFileAttribute(OWNER_ONLY)) else Files.createTempFile(file.parent, "sync-key", ".tmp")
            Files.newOutputStream(tmp).use { store.store(it, PASSWORD) }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE)
            return DesktopIdentity(keys.private, cert)
        }
    }
}
