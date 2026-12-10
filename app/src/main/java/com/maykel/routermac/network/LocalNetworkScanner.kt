package com.maykel.routermac.network

import java.io.File
import java.net.InetAddress
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** Best-effort host discovery. It does not equate a missing response with a disconnected device. */
class LocalNetworkScanner(
    private val maximumHosts: Int = 512,
    private val probeTimeoutMillis: Int = 300,
    private val scanTimeoutSeconds: Long = 18,
    private val protocolDiscovery: ProtocolHostDiscovery? = null,
    arpNeighborReader: (() -> List<Pair<String, String>>)? = null,
    private val reachabilityProbe: (String, Int) -> Boolean = { host, timeout ->
        InetAddress.getByName(host).isReachable(timeout)
    },
) {
    private val arpNeighborReader = arpNeighborReader ?: { readSystemArpNeighbors() }

    fun scan(network: NetworkSnapshot): DiscoveryReport {
        if (!network.hasUsableIpv4Subnet) {
            return DiscoveryReport(network, emptyList(), 0, false, System.currentTimeMillis())
        }

        val local = requireNotNull(network.localAddress)
        val prefix = requireNotNull(network.prefixLength)
        val range = hostRange(local, prefix, maximumHosts)
        val observations = mutableListOf<DeviceObservation>()

        arpNeighborReader().forEach { neighbor ->
            if (sameSubnet(neighbor.first, local, prefix)) {
                observations += DeviceObservation(
                    source = DeviceDataSource.ARP_NEIGHBOR_TABLE,
                    ipAddress = neighbor.first,
                    macAddress = neighbor.second,
                    observedAtEpochMillis = System.currentTimeMillis(),
                )
            }
        }

        val targets = range.addresses.filterNot { it == local }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(24)
        try {
            val tasks = targets.map { host ->
                Callable {
                    val responded = try {
                        reachabilityProbe(host, probeTimeoutMillis)
                    } catch (_: Exception) {
                        false
                    }
                    if (responded) host else null
                }
            }
            pool.invokeAll(tasks, scanTimeoutSeconds, TimeUnit.SECONDS)
                .forEach { future ->
                    if (!future.isCancelled) {
                        try {
                            future.get()?.let { host ->
                                val arpMac = observations.lastOrNull {
                                    it.source == DeviceDataSource.ARP_NEIGHBOR_TABLE && it.ipAddress == host
                                }?.macAddress
                                observations += DeviceObservation(
                                    source = DeviceDataSource.REACHABILITY_PROBE,
                                    ipAddress = host,
                                    macAddress = arpMac,
                                    observedAtEpochMillis = System.currentTimeMillis(),
                                )
                            }
                        } catch (_: Exception) {
                            // A failed or timed out probe is not evidence that a device is offline.
                        }
                    }
                }
        } finally {
            pool.shutdownNow()
        }

        runCatching { protocolDiscovery?.discover(network).orEmpty() }
            .getOrDefault(emptyList())
            .filter { runCatching { sameSubnet(it.ipAddress, local, prefix) }.getOrDefault(false) }
            .forEach { host ->
                val source = host.source.toDeviceDataSource() ?: return@forEach
                observations += DeviceObservation(
                    source = source,
                    ipAddress = host.ipAddress,
                    hostName = host.name,
                    observedAtEpochMillis = System.currentTimeMillis(),
                )
            }

        return DiscoveryReport(
            network = network,
            devices = DeviceMerger.merge(observations),
            scannedHosts = targets.size,
            wasRangeLimited = range.limited,
            completedAtEpochMillis = System.currentTimeMillis(),
        )
    }

    private fun readSystemArpNeighbors(): List<Pair<String, String>> = try {
        File("/proc/net/arp").useLines { lines ->
            lines.drop(1).mapNotNull { row ->
                val columns = row.trim().split(Regex("\\s+"))
                if (columns.size < 4) return@mapNotNull null
                val flags = columns[2].removePrefix("0x").toIntOrNull(16) ?: return@mapNotNull null
                if ((flags and 0x2) == 0) return@mapNotNull null
                val ip = columns[0]
                val mac = columns[3].uppercase()
                if (MAC_PATTERN.matches(mac) && runCatching { ipv4ToLong(ip) }.isSuccess) ip to mac else null
            }.toList()
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun sameSubnet(address: String, local: String, prefix: Int): Boolean {
        val mask = (0xffff_ffffL shl (32 - prefix)) and 0xffff_ffffL
        return (ipv4ToLong(address) and mask) == (ipv4ToLong(local) and mask)
    }

    private fun DiscoverySource.toDeviceDataSource(): DeviceDataSource? = when (this) {
        DiscoverySource.REACHABILITY_PROBE -> DeviceDataSource.REACHABILITY_PROBE
        DiscoverySource.ARP_NEIGHBOR_TABLE -> DeviceDataSource.ARP_NEIGHBOR_TABLE
        DiscoverySource.MDNS -> DeviceDataSource.MDNS
        DiscoverySource.SSDP -> DeviceDataSource.SSDP
        DiscoverySource.ROUTER -> null
    }

    internal data class HostRange(val addresses: List<String>, val limited: Boolean)

    internal fun hostRange(local: String, prefix: Int, limit: Int): HostRange {
        require(prefix in 8..30)
        val ip = ipv4ToLong(local)
        val mask = (0xffff_ffffL shl (32 - prefix)) and 0xffff_ffffL
        val network = ip and mask
        val broadcast = network or (mask xor 0xffff_ffffL)
        val fullCount = (broadcast - network - 1).coerceAtLeast(0).toInt()
        val count = min(fullCount, limit)
        val localOffset = (ip - network).toInt()
        val firstOffset = (localOffset - count / 2).coerceIn(1, fullCount - count + 1)
        val addresses = (firstOffset until firstOffset + count).map { offset -> longToIpv4(network + offset) }
        return HostRange(addresses, fullCount > limit)
    }

    private fun ipv4ToLong(address: String): Long {
        val octets = address.split('.').map { it.toInt() }
        require(octets.size == 4 && octets.all { it in 0..255 })
        return (octets[0].toLong() shl 24) or (octets[1].toLong() shl 16) or
            (octets[2].toLong() shl 8) or octets[3].toLong()
    }

    private fun longToIpv4(value: Long): String = listOf(24, 16, 8, 0)
        .joinToString(".") { ((value ushr it) and 0xff).toString() }

    companion object {
        private val MAC_PATTERN = Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){5}$")
    }
}
