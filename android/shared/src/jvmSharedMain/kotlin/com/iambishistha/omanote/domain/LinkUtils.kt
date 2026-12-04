package com.iambishistha.omanote.domain

import java.net.IDN

/**
 * Port of packages/shared/src/link-utils.ts. The web leans on the browser's WHATWG `URL`
 * parser, so [WhatwgUrl] implements the part of that standard these helpers rely on:
 * special-scheme authority parsing, lowercase and punycode hosts, default ports dropped,
 * dot segments resolved, and the path/query/fragment percent-encode sets.
 */
internal data class WhatwgUrl(
    val scheme: String,
    val userinfo: String?,
    val host: String,
    val port: String?,
    val path: String,
    val query: String?,
    val fragment: String?,
) {
    fun serialize(): String = buildString {
        append(scheme).append("://")
        if (userinfo != null) append(userinfo).append('@')
        append(host)
        if (port != null) append(':').append(port)
        append(path)
        if (query != null) append('?').append(query)
        if (fragment != null) append('#').append(fragment)
    }

    companion object {
        private val DEFAULT_PORTS = mapOf("http" to "80", "https" to "443", "ws" to "80", "wss" to "443", "ftp" to "21")
        private val FORBIDDEN_HOST = setOf(' ', '#', '%', '/', ':', '<', '>', '?', '@', '[', '\\', ']', '^', '|')
        private const val PATH_SET = " \"#<>?`{}"
        private const val USERINFO_SET = "$PATH_SET/:;=@[\\]^|"
        private const val QUERY_SET = " \"#<>'"
        private const val FRAGMENT_SET = " \"<>`"

        private fun encode(s: String, set: String): String = buildString {
            for (b in s.toByteArray(Charsets.UTF_8)) {
                val c = b.toInt() and 0xFF
                if (c < 0x21 || c > 0x7E || c.toChar() in set) append('%').append("%02X".format(c)) else append(c.toChar())
            }
        }

        private fun isSingleDot(s: String) = s == "." || s.equals("%2e", ignoreCase = true)
        private fun isDoubleDot(s: String) = s == ".." || s.lowercase() in setOf(".%2e", "%2e.", "%2e%2e")

        /** Parses an absolute URL with a special scheme (http, https, ws, wss, ftp); null when invalid or not special. */
        fun parse(raw: String): WhatwgUrl? {
            val input = raw.trim { it <= ' ' }.replace(Regex("[\\t\\n\\r]"), "")
            val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.\\-]*):").find(input) ?: return null
            val scheme = schemeMatch.groupValues[1].lowercase()
            if (scheme !in DEFAULT_PORTS) return null
            var rest = input.substring(schemeMatch.value.length).trimStart('/', '\\')
            val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }.let { if (it < 0) rest.length else it }
            val authority = rest.substring(0, authorityEnd)
            rest = rest.substring(authorityEnd)
            val at = authority.lastIndexOf('@')
            // Username and password split at the first ':' and encoded separately; an empty
            // password drops the ':' and empty credentials drop the '@'.
            val userinfo = if (at >= 0) {
                val raw = authority.substring(0, at)
                val colon = raw.indexOf(':')
                val user = encode(if (colon >= 0) raw.substring(0, colon) else raw, USERINFO_SET)
                val pass = if (colon >= 0) encode(raw.substring(colon + 1), USERINFO_SET) else ""
                (if (pass.isNotEmpty()) "$user:$pass" else user).takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val hostPort = if (at >= 0) authority.substring(at + 1) else authority
            val (hostRaw, portRaw) = if (hostPort.startsWith("[")) {
                val close = hostPort.indexOf(']')
                if (close < 0) return null
                hostPort.substring(0, close + 1) to hostPort.substring(close + 1).removePrefix(":").takeIf { hostPort.length > close + 1 }
            } else {
                val colon = hostPort.lastIndexOf(':')
                if (colon >= 0) hostPort.substring(0, colon) to hostPort.substring(colon + 1) else hostPort to null
            }
            if (hostRaw.isEmpty()) return null
            val host = if (hostRaw.startsWith("[")) {
                hostRaw.lowercase()
            } else {
                val decoded = java.net.URLDecoder.decode(hostRaw.replace("+", "%2B"), "UTF-8")
                if (decoded.any { it in FORBIDDEN_HOST || it < ' ' || it == '\u007F' }) return null
                val ascii = runCatching { IDN.toASCII(decoded.lowercase(), IDN.ALLOW_UNASSIGNED) }.getOrNull() ?: return null
                if (ascii.isEmpty() || ascii.any { it in FORBIDDEN_HOST }) return null
                ascii.lowercase()
            }
            val port = when {
                portRaw == null || portRaw.isEmpty() -> null
                !portRaw.all { it.isDigit() } -> return null
                else -> {
                    val n = portRaw.toBigInteger()
                    if (n > 65535.toBigInteger()) return null
                    n.toString().takeIf { it != DEFAULT_PORTS[scheme] }
                }
            }
            val hashAt = rest.indexOf('#')
            val fragment = if (hashAt >= 0) encode(rest.substring(hashAt + 1), FRAGMENT_SET) else null
            if (hashAt >= 0) rest = rest.substring(0, hashAt)
            val queryAt = rest.indexOf('?')
            val query = if (queryAt >= 0) encode(rest.substring(queryAt + 1), QUERY_SET) else null
            if (queryAt >= 0) rest = rest.substring(0, queryAt)
            val segments = mutableListOf<String>()
            val parts = rest.replace('\\', '/').split('/').drop(1)
            parts.forEachIndexed { i, seg ->
                val last = i == parts.lastIndex
                when {
                    isDoubleDot(seg) -> {
                        if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                        if (last) segments += ""
                    }
                    isSingleDot(seg) -> if (last) segments += ""
                    else -> segments += encode(seg, PATH_SET)
                }
            }
            val path = "/" + segments.joinToString("/")
            return WhatwgUrl(scheme, userinfo, host, port, path, query, fragment)
        }
    }
}

fun normalizeLinkUrl(input: String): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    val candidate = if (Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) trimmed else guessHttpsUrl(trimmed) ?: return null
    val url = WhatwgUrl.parse(candidate) ?: return null
    return if (url.scheme == "http" || url.scheme == "https") url.serialize() else null
}

private fun guessHttpsUrl(input: String): String? {
    val t = input.trim()
    if (t.isEmpty() || t.any { it.isWhitespace() } || '.' !in t || t.startsWith(".") || t.endsWith(".")) return null
    return "https://$t"
}
