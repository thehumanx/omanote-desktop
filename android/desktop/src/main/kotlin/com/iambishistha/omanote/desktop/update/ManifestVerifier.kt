package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.ui.update.Release
import kotlinx.serialization.json.Json
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private val json = Json { ignoreUnknownKeys = true }

/** The DER header that turns a raw 32-byte Ed25519 key into the X.509 form Java reads. */
private val ED25519_X509_PREFIX = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00)

/**
 * The release [manifest] describes, if [signatureBase64] is our Ed25519 signature of exactly those
 * bytes under [publicKey] (raw, 32 bytes). Anything else (a changed byte, another key, a captive
 * portal's page, a broken signature) gives null: an update is only ever offered from a signed manifest.
 */
fun verifyManifest(manifest: ByteArray, signatureBase64: String, publicKey: ByteArray): Release? = runCatching {
    val key = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(ED25519_X509_PREFIX + publicKey))
    val signature = Base64.getDecoder().decode(signatureBase64.trim())
    val ok = Signature.getInstance("Ed25519").run { initVerify(key); update(manifest); verify(signature) }
    if (ok) json.decodeFromString(Release.serializer(), manifest.decodeToString()) else null
}.getOrNull()

/** Which installer this copy of the app came from, as `latest.json` names them. */
fun platformKey(osName: String, osArch: String, appImage: String?): String = when {
    osName.startsWith("Windows", ignoreCase = true) -> "windows-x64"
    osName.startsWith("Mac", ignoreCase = true) -> if (osArch.contains("aarch64") || osArch.contains("arm")) "macos-arm64" else "macos-x64"
    appImage != null -> "linux-appimage"
    else -> "linux-deb"
}
