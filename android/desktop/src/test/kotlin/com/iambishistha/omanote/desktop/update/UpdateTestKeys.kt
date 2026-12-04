package com.iambishistha.omanote.desktop.update

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

/** A throwaway Ed25519 pair for tests, and a manifest signed with it. */
object UpdateTestKeys {
    val pair: KeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val other: KeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    /** The raw 32-byte public key: the last 32 bytes of its X.509 encoding. */
    fun raw(pair: KeyPair): ByteArray = pair.public.encoded.takeLast(32).toByteArray()

    fun sign(bytes: ByteArray, with: KeyPair = pair): String =
        Base64.getEncoder().encodeToString(Signature.getInstance("Ed25519").run { initSign(with.private); update(bytes); sign() })

    fun manifest(version: String, platforms: Map<String, Triple<String, Long, String>>): String =
        """{"version":"$version","notes":"Notes for $version","platforms":{""" +
            platforms.entries.joinToString(",") { (k, v) -> """"$k":{"url":"${v.first}","size":${v.second},"sha256":"${v.third}"}""" } + "}}"
}
