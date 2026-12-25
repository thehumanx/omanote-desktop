package com.iambishistha.omanote.system.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.iambishistha.omanote.data.sync.Discovery
import com.iambishistha.omanote.data.sync.Found
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.retryWhen
import java.util.concurrent.Executors

/**
 * Finding paired devices on the Wi-Fi with Android's network service discovery (spec §6): this
 * device advertises `_omanote._tcp` with only its device id; each one seen is resolved to an
 * address. The Wi-Fi multicast lock is held only while discovery runs.
 */
class NsdDiscovery(context: Context) : Discovery {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val lock = wifi.createMulticastLock("omanote-sync").apply { setReferenceCounted(false) }
    private var registration: NsdManager.RegistrationListener? = null

    override fun advertise(deviceId: String, port: Int) {
        lock.acquire()
        val info = NsdServiceInfo().apply {
            serviceName = "omanote-" + deviceId.take(8)
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("id", deviceId)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) {}
        }
        registration = listener
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    /** Looks again after a start that failed (Android limits how many apps look at once). */
    override fun found(): Flow<Found> = look().retryWhen { _, attempt -> delay(minOf(5_000L * (attempt + 1), 60_000L)); true }

    private fun look(): Flow<Found> = callbackFlow {
        // One resolve at a time: older Android refuses a second while one is running.
        val resolver = Executors.newSingleThreadExecutor()
        lock.acquire()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, error: Int) { close(java.io.IOException("Network discovery failed: $error")) }
            override fun onStopDiscoveryFailed(serviceType: String, error: Int) {}
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                if (!resolver.isShutdown) resolver.execute {
                    val done = java.util.concurrent.CountDownLatch(1)
                    @Suppress("DEPRECATION")
                    nsd.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, error: Int) { done.countDown() }
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val id = info.attributes["id"]?.decodeToString()
                            @Suppress("DEPRECATION") val host = info.host?.hostAddress
                            if (id != null && host != null) trySend(Found(id, host, info.port))
                            done.countDown()
                        }
                    })
                    done.await(10, java.util.concurrent.TimeUnit.SECONDS)
                }
            }
        }
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose {
            runCatching { nsd.stopServiceDiscovery(listener) }
            resolver.shutdownNow()
        }
    }

    override fun stop() {
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
        if (lock.isHeld) lock.release()
    }

    private companion object {
        const val SERVICE_TYPE = "_omanote._tcp."
    }
}
