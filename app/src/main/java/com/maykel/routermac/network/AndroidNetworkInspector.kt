package com.maykel.routermac.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address

class AndroidNetworkInspector(context: Context) {
    private val connectivity = requireNotNull(context.getSystemService(ConnectivityManager::class.java))

    fun currentNetwork(): NetworkSnapshot {
        val active = connectivity.activeNetwork ?: return NetworkSnapshot(wifiConnected = false)
        val capabilities = connectivity.getNetworkCapabilities(active)
            ?: return NetworkSnapshot(wifiConnected = false)
        val wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        if (!wifi) return NetworkSnapshot(wifiConnected = false)

        val links = connectivity.getLinkProperties(active)
            ?: return NetworkSnapshot(wifiConnected = true)
        val address = links.linkAddresses.firstOrNull { it.address is Inet4Address }
        val gateway = links.routes.firstOrNull {
            it.isDefaultRoute && it.gateway is Inet4Address
        }?.gateway?.hostAddress

        return NetworkSnapshot(
            wifiConnected = true,
            gateway = gateway,
            localAddress = address?.address?.hostAddress,
            prefixLength = address?.prefixLength,
        )
    }
}
