package com.maykel.routermac.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets

/** Best-effort SSDP and DNS-SD/mDNS discovery on the current Wi-Fi network. */
class AndroidStandardProtocolDiscovery(context: Context) : ProtocolHostDiscovery {
    private val appContext = context.applicationContext
    private val connectivity = requireNotNull(appContext.getSystemService(ConnectivityManager::class.java))
    private val wifi = appContext.getSystemService(WifiManager::class.java)

    override fun discover(network: NetworkSnapshot): List<ProtocolHost> {
        if (!network.wifiConnected) return emptyList()
        val activeNetwork = connectivity.activeNetwork ?: return emptyList()
        val capabilities = connectivity.getNetworkCapabilities(activeNetwork) ?: return emptyList()
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return emptyList()
        val interfaceName = connectivity.getLinkProperties(activeNetwork)?.interfaceName ?: return emptyList()
        val networkInterface = runCatching { NetworkInterface.getByName(interfaceName) }.getOrNull()
            ?: return emptyList()

        val lock = runCatching { wifi?.createMulticastLock("router-mac-discovery") }.getOrNull()
            ?: return emptyList()
        return try {
            lock.setReferenceCounted(false)
            lock.acquire()
            (discoverSsdp(activeNetwork, networkInterface) + discoverMdns(activeNetwork, networkInterface))
                .groupBy { it.ipAddress }
                .map { (ip, matches) ->
                    val namedMatch = matches.firstOrNull { !it.name.isNullOrBlank() }
                    ProtocolHost(
                        ipAddress = ip,
                        source = namedMatch?.source ?: matches.first().source,
                        name = namedMatch?.name,
                    )
                }
        } catch (_: Exception) {
            emptyList()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private fun discoverSsdp(network: Network, networkInterface: NetworkInterface): List<ProtocolHost> =
        runCatching {
            withSocket(network, networkInterface) { socket ->
                socket.soTimeout = RECEIVE_SLICE_MS
                val request = listOf(
                    "M-SEARCH * HTTP/1.1",
                    "HOST: 239.255.255.250:1900",
                    "MAN: \"ssdp:discover\"",
                    "MX: 1",
                    "ST: ssdp:all",
                    "",
                    "",
                ).joinToString("\r\n").toByteArray(StandardCharsets.US_ASCII)
                socket.send(DatagramPacket(request, request.size, InetSocketAddress(SSDP_GROUP, SSDP_PORT)))
                receive(socket, SSDP_WINDOW_MS) { packet ->
                    val payload = String(packet.data, packet.offset, packet.length, StandardCharsets.US_ASCII)
                    if (ProtocolPacketParser.isSsdpResponse(payload)) {
                        ProtocolHost(packet.address.hostAddress ?: return@receive null, DiscoverySource.SSDP)
                    } else null
                }
            }
        }.getOrDefault(emptyList())

    private fun discoverMdns(network: Network, networkInterface: NetworkInterface): List<ProtocolHost> =
        runCatching {
            withSocket(network, networkInterface) { socket ->
                socket.soTimeout = RECEIVE_SLICE_MS
                val request = ProtocolPacketParser.buildMdnsQuery(MDNS_SERVICE_TYPES)
                socket.send(DatagramPacket(request, request.size, InetSocketAddress(MDNS_GROUP, MDNS_PORT)))
                receive(socket, MDNS_WINDOW_MS) { packet ->
                    val sourceIp = packet.address.hostAddress ?: return@receive null
                    val name = ProtocolPacketParser.parseMdnsPtrName(
                        packet.data.copyOfRange(packet.offset, packet.offset + packet.length),
                    )
                        ?: return@receive null
                    ProtocolHost(sourceIp, DiscoverySource.MDNS, name)
                }
            }
        }.getOrDefault(emptyList())

    private fun <T> withSocket(
        network: Network,
        networkInterface: NetworkInterface,
        action: (MulticastSocket) -> T,
    ): T {
        val socket = MulticastSocket(null)
        try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(0))
            network.bindSocket(socket)
            socket.networkInterface = networkInterface
            socket.timeToLive = 2
            return action(socket)
        } finally {
            socket.close()
        }
    }

    private fun <T> receive(
        socket: MulticastSocket,
        windowMillis: Long,
        parse: (DatagramPacket) -> T?,
    ): List<T> {
        val found = linkedMapOf<String, T>()
        val endAt = System.currentTimeMillis() + windowMillis
        while (System.currentTimeMillis() < endAt) {
            val packet = DatagramPacket(ByteArray(MAX_PACKET_BYTES), MAX_PACKET_BYTES)
            try {
                socket.receive(packet)
                val value = parse(packet) ?: continue
                val ip = packet.address.hostAddress ?: continue
                found.putIfAbsent(ip, value)
            } catch (_: java.net.SocketTimeoutException) {
                // Keep the short polling slices so the scan can finish at its deadline.
            }
        }
        return found.values.toList()
    }

    companion object {
        private const val SSDP_GROUP = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val MDNS_GROUP = "224.0.0.251"
        private const val MDNS_PORT = 5353
        private const val RECEIVE_SLICE_MS = 200
        private const val SSDP_WINDOW_MS = 1_500L
        private const val MDNS_WINDOW_MS = 1_500L
        private const val MAX_PACKET_BYTES = 8_192
        private val MDNS_SERVICE_TYPES = listOf(
            "_services._dns-sd._udp.local",
            "_http._tcp.local",
            "_https._tcp.local",
            "_workstation._tcp.local",
            "_airplay._tcp.local",
            "_googlecast._tcp.local",
            "_ipp._tcp.local",
            "_printer._tcp.local",
            "_smb._tcp.local",
        )
    }
}
