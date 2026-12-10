package com.maykel.routermac.network

data class NetworkSnapshot(
    val wifiConnected: Boolean,
    val gateway: String? = null,
    val localAddress: String? = null,
    val prefixLength: Int? = null,
) {
    val subnetCidr: String?
        get() {
            val address = localAddress ?: return null
            val prefix = prefixLength?.takeIf { it in 0..32 } ?: return null
            val octets = address.split('.').mapNotNull { it.toLongOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return null
            val ip = octets.fold(0L) { value, octet -> (value shl 8) or octet }
            val mask = if (prefix == 0) 0L else (0xffff_ffffL shl (32 - prefix)) and 0xffff_ffffL
            val network = ip and mask
            val networkAddress = listOf(24, 16, 8, 0).joinToString(".") {
                ((network ushr it) and 0xff).toString()
            }
            return "$networkAddress/$prefix"
        }

    val hasUsableIpv4Subnet: Boolean
        get() = wifiConnected && gateway != null && localAddress != null &&
            prefixLength != null && prefixLength in 8..30
}

data class DeviceRecord(
    val ipAddress: String,
    val macAddress: String? = null,
    val name: String? = null,
    val manufacturer: String? = null,
    val presence: Presence = Presence.UNKNOWN,
    val source: DiscoverySource,
    val lastSeenEpochMillis: Long,
    val status: DeviceStatus = DeviceStatus.UNKNOWN,
    val observations: List<DeviceObservation> = emptyList(),
)

/** Status is only authoritative when a router observation explicitly reports it. */
enum class DeviceStatus { ONLINE, OFFLINE, UNKNOWN }

enum class DeviceDataSource { LAN, DHCP, WLAN, TOPOLOGY, REACHABILITY_PROBE, ARP_NEIGHBOR_TABLE, MDNS, SSDP }

/** One source's view of a device. Null fields mean that source did not report that field. */
data class DeviceObservation(
    val source: DeviceDataSource,
    val ipAddress: String? = null,
    val macAddress: String? = null,
    val hostName: String? = null,
    val status: DeviceStatus? = null,
    val remainingLeaseTime: String? = null,
    val port: String? = null,
    val wifiBand: String? = null,
    val networkName: String? = null,
    val observedAtEpochMillis: Long,
)

/** Combines router tables and local discovery without discarding source provenance. */
object DeviceMerger {
    fun merge(observations: List<DeviceObservation>): List<DeviceRecord> {
        val groups = mutableListOf<MutableList<DeviceObservation>>()
        val ambiguousIps = observations.groupBy { it.ipAddress?.takeIf(String::isNotBlank) }
            .filterKeys { it != null }
            .filterValues { rows -> rows.mapNotNull { normalizeMac(it.macAddress) }.distinct().size > 1 }
            .keys
        observations.forEach { observation ->
            val mac = normalizeMac(observation.macAddress)
            val ip = observation.ipAddress?.takeIf(String::isNotBlank)
            val ipMatches = groups.filter { group ->
                val groupMacs = group.mapNotNull { normalizeMac(it.macAddress) }.toSet()
                val groupIps = group.mapNotNull { it.ipAddress?.takeIf(String::isNotBlank) }.toSet()
                ip != null && ip in groupIps && if (ip in ambiguousIps) {
                    mac == null && groupMacs.isEmpty()
                } else {
                    mac == null || groupMacs.isEmpty() || mac in groupMacs
                }
            }
            val matchingMac = groups.filter { group ->
                mac != null && group.any { normalizeMac(it.macAddress) == mac }
            }
            // An IP-only row may join a MAC group only when that IP identifies one
            // unambiguous MAC. It must never bridge two devices that reused an IP.
            val ipMatchMacs = ipMatches.flatMap { group -> group.mapNotNull { normalizeMac(it.macAddress) } }.toSet()
            val matches = when {
                mac != null -> (matchingMac + ipMatches.filter { group ->
                    group.none { normalizeMac(it.macAddress) != null }
                }).distinct()
                ipMatchMacs.size <= 1 -> ipMatches
                else -> emptyList()
            }
            if (matches.isEmpty()) {
                groups += mutableListOf(observation)
            } else {
                val target = matches.first()
                target += observation
                matches.drop(1).forEach { other ->
                    target += other
                    groups.remove(other)
                }
            }
        }
        return groups.mapNotNull(::toDevice).sortedWith(compareBy({ it.ipAddress }, { it.macAddress.orEmpty() }))
    }

    private fun toDevice(group: List<DeviceObservation>): DeviceRecord? {
        val latestFirst = group.sortedByDescending { it.observedAtEpochMillis }
        val statuses = group.asSequence()
            .filter { it.source in ROUTER_STATUS_SOURCES }
            .mapNotNull { it.status }
            .distinct()
            .toList()
        val status = if (statuses.size == 1) statuses.single() else DeviceStatus.UNKNOWN
        val ip = latestFirst.firstNotNullOfOrNull { it.ipAddress?.takeIf(String::isNotBlank) } ?: return null
        val mac = group.firstNotNullOfOrNull { normalizeMac(it.macAddress) }
        val hostName = latestFirst.firstNotNullOfOrNull { it.hostName?.takeIf(String::isNotBlank) }
        val source = latestFirst.first().source.toDiscoverySource()
        return DeviceRecord(
            ipAddress = ip,
            macAddress = mac,
            name = hostName,
            presence = when {
                status == DeviceStatus.ONLINE -> Presence.RESPONDED
                group.any { it.source in setOf(DeviceDataSource.REACHABILITY_PROBE, DeviceDataSource.MDNS, DeviceDataSource.SSDP) } -> Presence.RESPONDED
                else -> Presence.UNKNOWN
            },
            source = source,
            lastSeenEpochMillis = group.maxOf { it.observedAtEpochMillis },
            status = status,
            observations = group.toList(),
        )
    }

    private fun normalizeMac(value: String?): String? = value?.trim()?.uppercase()
        ?.takeIf { MAC_PATTERN.matches(it) }

    private fun DeviceDataSource.toDiscoverySource(): DiscoverySource = when (this) {
        DeviceDataSource.LAN, DeviceDataSource.DHCP -> DiscoverySource.ROUTER
        DeviceDataSource.WLAN, DeviceDataSource.TOPOLOGY -> DiscoverySource.ROUTER
        DeviceDataSource.REACHABILITY_PROBE -> DiscoverySource.REACHABILITY_PROBE
        DeviceDataSource.ARP_NEIGHBOR_TABLE -> DiscoverySource.ARP_NEIGHBOR_TABLE
        DeviceDataSource.MDNS -> DiscoverySource.MDNS
        DeviceDataSource.SSDP -> DiscoverySource.SSDP
    }

    private val MAC_PATTERN = Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){5}$")
    private val ROUTER_STATUS_SOURCES = setOf(
        DeviceDataSource.LAN,
        DeviceDataSource.DHCP,
        DeviceDataSource.WLAN,
        DeviceDataSource.TOPOLOGY,
    )
}

/** A MAC is the only stable identity currently safe for persisted "new device" labels. */
fun DeviceRecord.stableIdentity(): String? = macAddress?.trim()?.uppercase()
    ?.takeIf { Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){5}$").matches(it) }

enum class Presence { RESPONDED, UNKNOWN }
enum class DiscoverySource { REACHABILITY_PROBE, ARP_NEIGHBOR_TABLE, MDNS, SSDP, ROUTER }

data class ProtocolHost(val ipAddress: String, val source: DiscoverySource, val name: String? = null)

fun interface ProtocolHostDiscovery {
    fun discover(network: NetworkSnapshot): List<ProtocolHost>
}

data class DiscoveryReport(
    val network: NetworkSnapshot,
    val devices: List<DeviceRecord>,
    val scannedHosts: Int,
    val wasRangeLimited: Boolean,
    val completedAtEpochMillis: Long,
    val warning: String? = null,
)

data class DeviceStatusCounts(val online: Int, val offline: Int, val unknown: Int) {
    companion object {
        fun from(devices: List<DeviceRecord>): DeviceStatusCounts = DeviceStatusCounts(
            online = devices.count { it.status == DeviceStatus.ONLINE },
            offline = devices.count { it.status == DeviceStatus.OFFLINE },
            unknown = devices.count { it.status == DeviceStatus.UNKNOWN },
        )
    }
}

fun DeviceRecord.statusDescription(): String = when (status) {
    DeviceStatus.ONLINE -> "EN LÍNEA · REPORTADO POR EL ROUTER"
    DeviceStatus.OFFLINE -> "FUERA DE LÍNEA · REPORTADO POR EL ROUTER"
    DeviceStatus.UNKNOWN -> if (presence == Presence.RESPONDED) {
        "RESPUESTA OBSERVADA · ESTADO SIN CONFIRMAR"
    } else {
        "ESTADO SIN CONFIRMAR"
    }
}
