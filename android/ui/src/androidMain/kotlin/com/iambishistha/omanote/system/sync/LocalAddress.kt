package com.iambishistha.omanote.system.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address

/** This device's IPv4 address on the Wi-Fi (or a cable), or null when there's none. With a VPN on, the active network is the VPN's. */
fun localNetworkAddress(context: Context): String? {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    @Suppress("DEPRECATION")
    val local = cm.allNetworks.firstOrNull { n ->
        cm.getNetworkCapabilities(n)?.let { c -> !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) } == true
    }
    val props = cm.getLinkProperties(local ?: cm.activeNetwork) ?: return null
    return props.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }?.hostAddress
}
