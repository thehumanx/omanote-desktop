package com.iambishistha.omanote.system.sync

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address

/** This device's IPv4 address on the network it's on (Wi-Fi), or null when there's none. */
fun localNetworkAddress(context: Context): String? {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val props = cm.getLinkProperties(cm.activeNetwork) ?: return null
    return props.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }?.hostAddress
}
