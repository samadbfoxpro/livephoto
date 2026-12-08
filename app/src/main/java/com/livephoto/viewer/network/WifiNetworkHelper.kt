package com.livephoto.viewer.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.net.SocketFactory

object WifiNetworkHelper {

    /**
     * Returns the active Wi-Fi Network (excluding VPNs) so LAN traffic can bypass VPN tunnels.
     */
    fun getWifiNetwork(context: Context): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        @Suppress("DEPRECATION")
        return cm.allNetworks.firstOrNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@firstOrNull false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    /**
     * Returns a SocketFactory bound to the Wi-Fi network when available, or the default factory.
     */
    fun getWifiSocketFactory(context: Context): SocketFactory {
        return getWifiNetwork(context)?.socketFactory ?: SocketFactory.getDefault()
    }

    /**
     * Returns the phone's Wi-Fi IPv4 address, ignoring VPN (tun0) interfaces.
     */
    fun getWifiIpv4Address(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wifiNet = getWifiNetwork(context)
        if (cm != null && wifiNet != null) {
            val linkProps = cm.getLinkProperties(wifiNet)
            linkProps?.linkAddresses?.forEach { linkAddr ->
                val addr = linkAddr.address
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    return addr.hostAddress
                }
            }
        }

        // Fallback to wlan0 / non-tun interfaces
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces().toList()
            val preferred = interfaces.filter {
                !it.name.startsWith("tun", ignoreCase = true) &&
                    !it.name.startsWith("ppp", ignoreCase = true) &&
                    !it.isLoopback
            }
            preferred
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }
}
