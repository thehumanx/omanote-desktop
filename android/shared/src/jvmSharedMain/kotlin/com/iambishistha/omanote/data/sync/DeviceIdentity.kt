package com.iambishistha.omanote.data.sync

import java.security.MessageDigest
import javax.net.ssl.X509KeyManager

/**
 * This device's key and self-signed certificate for the sync connection. The key never leaves
 * the platform's key store (the Android Keystore; the OS keychain on desktop); a paired device
 * pins the certificate by its SHA-256.
 */
interface DeviceIdentity {
    val keyManager: X509KeyManager
    val certificateDer: ByteArray
    val certSha256: String
}

fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
