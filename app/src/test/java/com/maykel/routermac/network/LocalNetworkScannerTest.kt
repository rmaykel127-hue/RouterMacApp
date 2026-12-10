package com.maykel.routermac.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkScannerTest {
    @Test
    fun scansUsableIpv4AddressesInsideSlash24() {
        val range = LocalNetworkScanner().hostRange("192.168.1.40", 24, 512)

        assertEquals(254, range.addresses.size)
        assertEquals("192.168.1.1", range.addresses.first())
        assertEquals("192.168.1.254", range.addresses.last())
        assertFalse(range.limited)
    }

    @Test
    fun capsLargeSubnetAndMarksTheResultPartial() {
        val range = LocalNetworkScanner(maximumHosts = 512).hostRange("10.20.200.17", 16, 512)

        assertEquals(512, range.addresses.size)
        assertEquals("10.20.199.17", range.addresses.first())
        assertTrue(range.limited)
    }

    @Test
    fun excludesNetworkAndBroadcastAddresses() {
        val range = LocalNetworkScanner().hostRange("192.168.10.1", 30, 512)

        assertEquals(listOf("192.168.10.1", "192.168.10.2"), range.addresses)
    }

    @Test
    fun failedReachabilityProbeDoesNotTurnAnArpObservationOffline() {
        val scanner = LocalNetworkScanner(
            probeTimeoutMillis = 1,
            protocolDiscovery = ProtocolHostDiscovery { emptyList() },
            arpNeighborReader = { listOf("192.0.2.2" to "AA:BB:CC:DD:EE:22") },
            reachabilityProbe = { _, _ -> false },
        )

        val report = scanner.scan(
            NetworkSnapshot(
                wifiConnected = true,
                gateway = "192.0.2.1",
                localAddress = "192.0.2.1",
                prefixLength = 30,
            ),
        )

        val device = report.devices.single()
        assertEquals(DeviceStatus.UNKNOWN, device.status)
        assertEquals(Presence.UNKNOWN, device.presence)
        assertEquals(listOf(DeviceDataSource.ARP_NEIGHBOR_TABLE), device.observations.map { it.source })
        assertTrue(report.devices.none { it.status == DeviceStatus.OFFLINE })
    }

    @Test
    fun scanMergesSameHostProtocolObservationsWithoutDroppingTheirSources() {
        val scanner = LocalNetworkScanner(
            protocolDiscovery = ProtocolHostDiscovery {
                listOf(
                    ProtocolHost("192.0.2.2", DiscoverySource.SSDP),
                    ProtocolHost("192.0.2.2", DiscoverySource.MDNS, "speaker"),
                )
            },
            arpNeighborReader = { emptyList() },
            reachabilityProbe = { _, _ -> false },
        )

        val report = scanner.scan(
            NetworkSnapshot(
                wifiConnected = true,
                gateway = "192.0.2.1",
                localAddress = "192.0.2.1",
                prefixLength = 30,
            ),
        )

        val device = report.devices.single()
        assertEquals(setOf(DeviceDataSource.MDNS, DeviceDataSource.SSDP), device.observations.map { it.source }.toSet())
        assertEquals("speaker", device.name)
        assertEquals(DeviceStatus.UNKNOWN, device.status)
        assertEquals(Presence.RESPONDED, device.presence)
    }
}
