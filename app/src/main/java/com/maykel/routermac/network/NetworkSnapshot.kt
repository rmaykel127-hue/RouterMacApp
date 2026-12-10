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
)

enum class Presence { RESPONDED, UNKNOWN }
enum class DiscoverySource { REACHABILITY_PROBE, ARP_NEIGHBOR_TABLE, MDNS, SSDP }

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
