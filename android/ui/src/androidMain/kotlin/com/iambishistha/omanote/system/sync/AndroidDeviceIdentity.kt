package com.iambishistha.omanote.system.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.iambishistha.omanote.data.sync.DeviceIdentity
import com.iambishistha.omanote.data.sync.sha256Hex
import java.math.BigInteger
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.X509KeyManager
import javax.security.auth.x500.X500Principal

/**
 * The sync key: EC P-256 in the Android Keystore (it never leaves it), with the self-signed
 * certificate the Keystore makes for it, made on first use and kept for 30 years.
 */
class AndroidDeviceIdentity private constructor(private val key: PrivateKey, private val cert: X509Certificate) : DeviceIdentity {
    override val certificateDer: ByteArray = cert.encoded
    override val certSha256: String = sha256Hex(cert.encoded)

    override val keyManager: X509KeyManager = object : X509KeyManager {
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
        override fun getCertificateChain(alias: String?) = arrayOf(cert)
        override fun getPrivateKey(alias: String?) = key
    }

    companion object {
        private const val ALIAS = "omanote-sync"

        /** This device's identity, made the first time. [deviceId] names the certificate. */
        fun load(deviceId: String): AndroidDeviceIdentity {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!store.containsAlias(ALIAS)) {
                val now = System.currentTimeMillis()
                val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                    .setCertificateSubject(X500Principal("CN=$deviceId"))
                    .setCertificateSerialNumber(BigInteger.valueOf(now))
                    .setCertificateNotBefore(Date(now - 86_400_000L))
                    .setCertificateNotAfter(Date(now + 30L * 365 * 86_400_000L))
                    .build()
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply { initialize(spec) }.generateKeyPair()
            }
            val entry = store.getEntry(ALIAS, null) as KeyStore.PrivateKeyEntry
            return AndroidDeviceIdentity(entry.privateKey, entry.certificate as X509Certificate)
        }
    }
}
