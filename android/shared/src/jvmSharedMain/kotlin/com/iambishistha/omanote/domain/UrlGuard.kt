package com.iambishistha.omanote.domain

/** Port of workers/shared/url-guard.ts's checks: http(s) only, and never a private or local host. */
private val BLOCKED_HOSTNAMES = setOf("localhost", "localhost.localdomain", "ip6-localhost")

fun isIpLiteral(host: String): Boolean = Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(host) || ':' in host

fun isAllowedPreviewTarget(url: String): Boolean {
    val parsed = WhatwgUrl.parse(url) ?: return false
    if (parsed.scheme != "http" && parsed.scheme != "https") return false
    val host = parsed.host.removePrefix("[").removeSuffix("]")
    if (host in BLOCKED_HOSTNAMES || host.endsWith(".local") || host.endsWith(".internal")) return false
    if (isIpLiteral(host) && isPrivateIpLiteral(host)) return false
    return true
}
