package com.iambishistha.omanote.desktop.sync

import com.iambishistha.omanote.data.sync.Discovery
import com.iambishistha.omanote.data.sync.Found
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.net.InetAddress
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

/**
 * Finding paired devices on the local network with multicast DNS (spec "Discovery"), as the phone
 * does with Android's NSD: this computer advertises `_omanote._tcp` with only its device id, and
 * each device seen is resolved to an address.
 */
class JmdnsDiscovery(private val address: () -> InetAddress? = { localNetworkInterface()?.second }) : Discovery {
    @Volatile private var dns: JmDNS? = null

    @Synchronized private fun dns(): JmDNS = dns ?: JmDNS.create(address(), "omanote").also { dns = it }

    override fun advertise(deviceId: String, port: Int) {
        dns().registerService(ServiceInfo.create(SERVICE_TYPE, "omanote-" + deviceId.take(8), port, 0, 0, mapOf("id" to deviceId)))
    }

    override fun found(): Flow<Found> = callbackFlow {
        val dns = dns()
        val listener = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) { dns.requestServiceInfo(event.type, event.name, 5_000) }
            override fun serviceRemoved(event: ServiceEvent) {}
            override fun serviceResolved(event: ServiceEvent) {
                val info = event.info
                val id = info.getPropertyString("id") ?: return
                val host = info.inet4Addresses.firstOrNull()?.hostAddress ?: return
                trySend(Found(id, host, info.port))
            }
        }
        dns.addServiceListener(SERVICE_TYPE, listener)
        awaitClose { runCatching { dns.removeServiceListener(SERVICE_TYPE, listener) } }
    }

    @Synchronized override fun stop() {
        dns?.let { runCatching { it.unregisterAllServices(); it.close() } }
        dns = null
    }

    private companion object {
        const val SERVICE_TYPE = "_omanote._tcp.local."
    }
}
