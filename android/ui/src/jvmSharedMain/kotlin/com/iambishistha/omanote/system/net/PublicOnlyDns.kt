package com.iambishistha.omanote.system.net

import okhttp3.Dns
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Resolves a name and refuses it if any address is private, loopback or link-local. The URL guard
 * only sees the host as written; on the web the fetch runs in a worker with no network behind it,
 * but the phone sits on the user's own network, so a public name pointing inside it is refused too.
 */
class PublicOnlyDns(private val upstream: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = upstream.lookup(hostname)
        if (addresses.any(::isNonPublic)) throw UnknownHostException("$hostname resolves to a private address")
        return addresses
    }
}

internal fun isNonPublic(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress) return true
    val b = address.address
    return when {
        address is Inet6Address -> (b[0].toInt() and 0xFE) == 0xFC // fc00::/7, unique local
        else -> (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64 // 100.64.0.0/10, carrier NAT
    }
}
