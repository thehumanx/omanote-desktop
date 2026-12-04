package com.iambishistha.omanote.desktop.sync

import java.net.Inet4Address
import java.net.NetworkInterface

/** Interfaces that aren't the Wi-Fi or the wired network: containers, VMs, VPNs. */
private val VIRTUAL = Regex("^(docker|veth|br-|virbr|vbox|vmnet|tun|tap|wg|tailscale|zt|lo)")

/**
 * This computer's IPv4 address on the local network (spec "Discovery": the pairing code carries
 * it), Wi-Fi first, then wired; null when there's none.
 */
fun localNetworkAddress(): String? = localNetworkInterface()?.second?.hostAddress

internal fun localNetworkInterface(): Pair<NetworkInterface, Inet4Address>? {
    val candidates = NetworkInterface.getNetworkInterfaces().toList()
        .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) && !VIRTUAL.containsMatchIn(it.name) }
        .mapNotNull { nic -> nic.inetAddresses.toList().filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.let { nic to it } }
    return candidates.minByOrNull { (nic, _) -> if (nic.name.startsWith("wl")) 0 else if (nic.name.startsWith("en") || nic.name.startsWith("eth")) 1 else 2 }
}
