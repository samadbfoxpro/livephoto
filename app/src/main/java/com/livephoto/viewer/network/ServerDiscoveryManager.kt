package com.livephoto.viewer.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import com.livephoto.viewer.model.DiscoveredServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Discovers a LivePhoto server on the local network using three parallel strategies:
 * 1. Android NSD (mDNS/Zeroconf) for `_livephoto._tcp.`
 * 2. UDP broadcast listener on port 45678
 * 3. Fast LAN /24 HTTP subnet scan on port 8765 (fallback when routers block broadcast/mDNS)
 */
class ServerDiscoveryManager(private val context: Context) {

    companion object {
        private const val TAG = "ServerDiscovery"
        const val NSD_SERVICE_TYPE = "_livephoto._tcp."
        const val UDP_DISCOVERY_PORT = 45678
        const val DEFAULT_HTTP_PORT = 8765
        private const val UDP_MAGIC_SERVICE = "livephoto"
    }

    private val probeClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(400, TimeUnit.MILLISECONDS)
            .readTimeout(400, TimeUnit.MILLISECONDS)
            .build()
    }

    fun discoverServers(): Flow<DiscoveredServer> = callbackFlow {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = wifiManager?.createMulticastLock("LivePhotoDiscoveryLock")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }

        val collectorJob = launch {
            merge(
                discoverViaNsd(),
                discoverViaUdp(),
                discoverViaSubnetScan()
            ).collect { server ->
                trySend(server)
            }
        }

        awaitClose {
            collectorJob.cancel()
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }
    }

    private fun discoverViaNsd(): Flow<DiscoveredServer> = callbackFlow {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (nsdManager == null) {
            close()
            return@callbackFlow
        }

        var discoveryListener: NsdManager.DiscoveryListener? = null

        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.d(TAG, "NSD discovery started for $regType")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                Log.d(TAG, "NSD service found: ${serviceInfo.serviceName} (${serviceInfo.serviceType})")
                if (!serviceInfo.serviceType.contains("livephoto", ignoreCase = true)) return

                @Suppress("DEPRECATION")
                nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        Log.w(TAG, "NSD resolve failed: $errorCode")
                    }

                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val hostAddress = resolved.host?.let { addr ->
                            if (addr is Inet4Address) addr.hostAddress else addr.hostAddress
                        } ?: return

                        val server = DiscoveredServer(
                            host = hostAddress,
                            port = resolved.port,
                            name = resolved.serviceName.ifBlank { "LivePhoto PC" }
                        )
                        Log.i(TAG, "NSD resolved server: $server")
                        trySend(server)
                    }
                })
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                Log.d(TAG, "NSD service lost: ${serviceInfo.serviceName}")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                Log.d(TAG, "NSD discovery stopped")
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "NSD start discovery failed: $errorCode")
                runCatching { nsdManager.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "NSD stop discovery failed: $errorCode")
            }
        }

        try {
            nsdManager.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start NSD discovery", e)
        }

        awaitClose {
            runCatching { discoveryListener.let { nsdManager.stopServiceDiscovery(it) } }
        }
    }

    private fun discoverViaUdp(): Flow<DiscoveredServer> = callbackFlow {
        val job = launch(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1500
                    bind(InetSocketAddress(UDP_DISCOVERY_PORT))
                }
                Log.d(TAG, "UDP discovery listening on port $UDP_DISCOVERY_PORT")
                val buffer = ByteArray(1024)
                while (isActive) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val payload = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        val senderIp = packet.address?.hostAddress ?: continue
                        parseUdpBeacon(payload, senderIp)?.let { server ->
                            Log.i(TAG, "UDP discovered server: $server")
                            trySend(server)
                        }
                    } catch (_: SocketTimeoutException) {
                        // Normal timeout to check coroutine cancellation
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "UDP discovery listener stopped: ${e.message}")
            } finally {
                runCatching { socket?.close() }
            }
        }

        awaitClose {
            job.cancel()
        }
    }

    private fun discoverViaSubnetScan(): Flow<DiscoveredServer> = callbackFlow {
        val job = launch(Dispatchers.IO) {
            // Give UDP/NSD a brief head start
            delay(1200)
            while (isActive) {
                val localIp = getLocalIpv4Address()
                if (localIp != null) {
                    val prefix = localIp.substringBeforeLast('.', "")
                    if (prefix.isNotBlank()) {
                        Log.d(TAG, "Starting LAN subnet scan on $prefix.1..254:$DEFAULT_HTTP_PORT")
                        val semaphore = Semaphore(48)
                        val probes = (1..254).map { octet ->
                            async {
                                val candidateIp = "$prefix.$octet"
                                if (candidateIp == localIp) return@async null
                                semaphore.withPermit {
                                    probeHttpServer(candidateIp, DEFAULT_HTTP_PORT)
                                }
                            }
                        }
                        val found = probes.awaitAll().filterNotNull()
                        found.forEach { server ->
                            Log.i(TAG, "Subnet scan discovered server: $server")
                            trySend(server)
                        }
                    }
                }
                delay(5000)
            }
        }

        awaitClose {
            job.cancel()
        }
    }

    private fun probeHttpServer(host: String, port: Int): DiscoveredServer? {
        val request = Request.Builder()
            .url("http://$host:$port/")
            .build()

        return runCatching {
            probeClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val json = JSONObject(body)
                if (json.optString("service") != "LivePhoto PC Server") return@use null
                val name = json.optString("name", "LivePhoto PC")
                DiscoveredServer(host = host, port = port, name = name)
            }
        }.getOrNull()
    }

    private fun getLocalIpv4Address(): String? {
        return WifiNetworkHelper.getWifiIpv4Address(context)
    }

    private fun parseUdpBeacon(payload: String, senderIp: String): DiscoveredServer? {
        return try {
            val json = JSONObject(payload)
            if (json.optString("service") != UDP_MAGIC_SERVICE) return null
            val port = json.optInt("port", DEFAULT_HTTP_PORT)
            val name = json.optString("name", "LivePhoto PC")
            val host = json.optString("host", "").ifBlank { senderIp }
            DiscoveredServer(host = host, port = port, name = name)
        } catch (e: Exception) {
            Log.d(TAG, "Ignoring non-JSON UDP packet on $UDP_DISCOVERY_PORT")
            null
        }
    }
}
