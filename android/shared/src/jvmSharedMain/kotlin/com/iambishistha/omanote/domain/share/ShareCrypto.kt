package com.iambishistha.omanote.domain.share

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the parts of one shared page (spec 2026-12-30-share-a-page-design). The viewer in the reader's
 * browser opens them (workers/share/public/share/_/viewer.js): `workers/share/vectors.json` holds the two to the same bytes.
 */
class ShareCrypto(private val id: String, linkKey: String) {
    private val key: ByteArray = hkdf(base64Url.decode(linkKey), salt = id.toByteArray(), info = "omanote share v1".toByteArray())

    /** [part]: "data", or a picture's name. It and the share's id are bound in, so parts can't be swapped. */
    fun seal(part: String, bytes: ByteArray): ByteArray = seal(part, bytes, random(NONCE))

    internal fun seal(part: String, bytes: ByteArray, nonce: ByteArray): ByteArray = nonce + cipher(Cipher.ENCRYPT_MODE, part, nonce).doFinal(bytes)

    internal fun open(part: String, sealed: ByteArray): ByteArray =
        cipher(Cipher.DECRYPT_MODE, part, sealed.copyOf(NONCE)).doFinal(sealed, NONCE, sealed.size - NONCE)

    /** The same picture always has the same name in this share, so it's sent once. It says nothing about the picture. */
    fun pictureName(bytes: ByteArray): String = hmac(key, bytes).copyOf(12).hex()

    /** Says whether two copies of what's shared are the same, and nothing about either to anyone without the key. */
    fun print(content: String): String = hmac(key, "print".toByteArray() + content.toByteArray()).hex()

    private fun cipher(mode: Int, part: String, nonce: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        updateAAD("omanote-share/v1/$id/$part".toByteArray())
    }

    companion object {
        private const val NONCE = 12
        private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private val secure = SecureRandom()
        private val encoder = Base64.getUrlEncoder().withoutPadding()
        private val base64Url = Base64.getUrlDecoder()

        private fun random(size: Int) = ByteArray(size).also(secure::nextBytes)

        fun newId(): String = String(CharArray(12) { LETTERS[secure.nextInt(LETTERS.length)] })
        /** 128 bits: what follows the "#". */
        fun newLinkKey(): String = encoder.encodeToString(random(16))
        /** 256 bits, kept on the owner's devices: it changes and stops the link. */
        fun newSecret(): String = encoder.encodeToString(random(32))

        /** What the server keeps of a secret. */
        fun hashOf(secret: String): String = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).hex()

        private fun hmac(key: ByteArray, bytes: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(bytes) }

        /** RFC 5869, for one block of output. */
        private fun hkdf(input: ByteArray, salt: ByteArray, info: ByteArray) = hmac(hmac(salt, input), info + 1)

        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    }
}
