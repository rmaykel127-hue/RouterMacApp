package com.maykel.routermac.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMergerTest {
    @Test
    fun mergesLanDhcpAndWlanByNormalizedMacWithoutLosingSources() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.22", "aa:bb:cc:dd:ee:01", "phone"),
                observation(DeviceDataSource.DHCP, "192.168.1.22", "AA:BB:CC:DD:EE:01", status = DeviceStatus.ONLINE)
                    .copy(remainingLeaseTime = "01:20:00", port = "LAN1"),
                observation(DeviceDataSource.WLAN, "192.168.1.22", "AA:BB:CC:DD:EE:01")
                    .copy(wifiBand = "5 GHz", networkName = "Home"),
            ),
        )

        assertEquals(1, records.size)
        assertEquals("AA:BB:CC:DD:EE:01", records.single().macAddress)
        assertEquals("phone", records.single().name)
        assertEquals(DeviceStatus.ONLINE, records.single().status)
        assertEquals(setOf(DeviceDataSource.LAN, DeviceDataSource.DHCP, DeviceDataSource.WLAN), records.single().observations.map { it.source }.toSet())
        assertEquals("01:20:00", records.single().observations.single { it.source == DeviceDataSource.DHCP }.remainingLeaseTime)
        assertEquals("LAN1", records.single().observations.single { it.source == DeviceDataSource.DHCP }.port)
        assertEquals("5 GHz", records.single().observations.single { it.source == DeviceDataSource.WLAN }.wifiBand)
    }

    @Test
    fun topologyIsRetainedAsItsOwnObservationSource() {
        val record = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.TOPOLOGY, "192.168.1.23", "AA:BB:CC:DD:EE:08")),
        ).single()

        assertEquals(DiscoverySource.ROUTER, record.source)
        assertEquals(listOf(DeviceDataSource.TOPOLOGY), record.observations.map { it.source })
        assertEquals(DeviceStatus.UNKNOWN, record.status)
    }

    @Test
    fun fallsBackToIpOnlyWhenOneObservationHasNoMac() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.30", mac = null, name = "unknown identity"),
                observation(DeviceDataSource.DHCP, "192.168.1.30", "AA:BB:CC:DD:EE:02", status = DeviceStatus.OFFLINE),
            ),
        )

        assertEquals(1, records.size)
        assertEquals("AA:BB:CC:DD:EE:02", records.single().macAddress)
        assertEquals(2, records.single().observations.size)
        assertEquals(DeviceStatus.OFFLINE, records.single().status)
    }

    @Test
    fun bridgesAnIpOnlyObservationIntoTheSameMacGroupRegardlessOfInputOrder() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.31", mac = null),
                observation(DeviceDataSource.DHCP, "192.168.1.32", "AA:BB:CC:DD:EE:12"),
                observation(DeviceDataSource.WLAN, "192.168.1.31", "AA:BB:CC:DD:EE:12"),
            ),
        )

        assertEquals(1, records.size)
        assertEquals(3, records.single().observations.size)
    }

    @Test
    fun doesNotMergeDifferentMacAddressesEvenWhenIpIsReused() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.40", "AA:BB:CC:DD:EE:03"),
                observation(DeviceDataSource.DHCP, "192.168.1.40", "AA:BB:CC:DD:EE:04"),
            ),
        )

        assertEquals(2, records.size)
    }

    @Test
    fun ipReassignmentKeepsMacIdentitiesSeparateAndDoesNotTransferStatus() {
        val observations = listOf(
            observation(DeviceDataSource.DHCP, "192.168.1.42", "AA:BB:CC:DD:EE:21", status = DeviceStatus.OFFLINE, time = 1),
            observation(DeviceDataSource.WLAN, "192.168.1.42", "AA:BB:CC:DD:EE:22", status = DeviceStatus.ONLINE, time = 2),
        )

        val records = DeviceMerger.merge(observations)

        assertEquals(2, records.size)
        assertEquals(
            mapOf("AA:BB:CC:DD:EE:21" to DeviceStatus.OFFLINE, "AA:BB:CC:DD:EE:22" to DeviceStatus.ONLINE),
            records.associate { it.macAddress!! to it.status },
        )
    }

    @Test
    fun sameMacKeepsIdentityWhenItsIpIsReassigned() {
        val record = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.DHCP, "192.168.1.43", "aa:bb:cc:dd:ee:23", time = 1),
                observation(DeviceDataSource.WLAN, "192.168.1.44", "AA:BB:CC:DD:EE:23", time = 2),
            ),
        ).single()

        assertEquals("AA:BB:CC:DD:EE:23", record.macAddress)
        assertEquals("192.168.1.44", record.ipAddress)
        assertEquals(2, record.observations.size)
    }

    @Test
    fun ipOnlyObservationCannotBridgeDevicesWithDifferentMacAddresses() {
        val rows = listOf(
            observation(DeviceDataSource.DHCP, "192.168.1.41", "AA:BB:CC:DD:EE:13"),
            observation(DeviceDataSource.WLAN, "192.168.1.41", "AA:BB:CC:DD:EE:14"),
            observation(DeviceDataSource.ARP_NEIGHBOR_TABLE, "192.168.1.41", mac = null),
        )
        val records = DeviceMerger.merge(rows)
        val reversedRecords = DeviceMerger.merge(rows.reversed())

        assertEquals(3, records.size)
        assertEquals(setOf("AA:BB:CC:DD:EE:13", "AA:BB:CC:DD:EE:14", null), records.map { it.macAddress }.toSet())
        assertEquals(3, reversedRecords.size)
        assertEquals(setOf("AA:BB:CC:DD:EE:13", "AA:BB:CC:DD:EE:14", null), reversedRecords.map { it.macAddress }.toSet())
    }

    @Test
    fun missingRouterStatusStaysUnknownRatherThanInferringOfflineOrOnline() {
        val record = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.LAN, "192.168.1.50", "AA:BB:CC:DD:EE:05")),
        ).single()

        assertEquals(DeviceStatus.UNKNOWN, record.status)
        assertEquals(Presence.UNKNOWN, record.presence)
    }

    @Test
    fun incompleteTopologyObservationIsRetainedWithoutInventedFields() {
        val observation = DeviceObservation(
            source = DeviceDataSource.TOPOLOGY,
            ipAddress = "192.168.1.55",
            macAddress = "AA:BB:CC:DD:EE:25",
            observedAtEpochMillis = 9,
        )

        val record = DeviceMerger.merge(listOf(observation)).single()

        assertEquals(listOf(observation), record.observations)
        assertEquals(null, record.name)
        assertEquals(null, record.manufacturer)
        assertEquals(DeviceStatus.UNKNOWN, record.status)
        assertEquals(Presence.UNKNOWN, record.presence)
    }

    @Test
    fun explicitOnlineAndOfflineStatusesMapToDistinctSafePresence() {
        val online = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.DHCP, "192.168.1.51", "AA:BB:CC:DD:EE:15", status = DeviceStatus.ONLINE)),
        ).single()
        val offline = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.DHCP, "192.168.1.52", "AA:BB:CC:DD:EE:16", status = DeviceStatus.OFFLINE)),
        ).single()

        assertEquals(DeviceStatus.ONLINE, online.status)
        assertEquals(Presence.RESPONDED, online.presence)
        assertEquals(DeviceStatus.OFFLINE, offline.status)
        assertEquals(Presence.UNKNOWN, offline.presence)
    }

    @Test
    fun localPositiveObservationDoesNotInventRouterOnlineStatus() {
        val record = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.MDNS, "192.168.1.53", mac = null)),
        ).single()

        assertEquals(DeviceStatus.UNKNOWN, record.status)
        assertEquals(Presence.RESPONDED, record.presence)
        assertEquals(listOf(DeviceDataSource.MDNS), record.observations.map { it.source })
    }

    @Test
    fun mergedLocalDiscoveryRetainsArpMdnsAndSsdpProvenance() {
        val record = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.ARP_NEIGHBOR_TABLE, "192.168.1.54", "AA:BB:CC:DD:EE:17"),
                observation(DeviceDataSource.MDNS, "192.168.1.54", mac = null, name = "speaker"),
                observation(DeviceDataSource.SSDP, "192.168.1.54", mac = null),
            ),
        ).single()

        assertEquals(
            setOf(DeviceDataSource.ARP_NEIGHBOR_TABLE, DeviceDataSource.MDNS, DeviceDataSource.SSDP),
            record.observations.map { it.source }.toSet(),
        )
        assertEquals(DeviceStatus.UNKNOWN, record.status)
        assertEquals("AA:BB:CC:DD:EE:17", record.macAddress)
        assertEquals("speaker", record.name)
    }

    @Test
    fun statusCountsNeverCountOfflineAsOnlineAndLabelsRemainDistinct() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.DHCP, "192.168.1.70", "AA:BB:CC:DD:EE:70", status = DeviceStatus.ONLINE),
                observation(DeviceDataSource.DHCP, "192.168.1.71", "AA:BB:CC:DD:EE:71", status = DeviceStatus.OFFLINE),
                observation(DeviceDataSource.ARP_NEIGHBOR_TABLE, "192.168.1.72", "AA:BB:CC:DD:EE:72"),
                observation(DeviceDataSource.MDNS, "192.168.1.73", mac = null),
            ),
        )
        val counts = DeviceStatusCounts.from(records)
        val offline = records.single { it.status == DeviceStatus.OFFLINE }

        assertEquals(DeviceStatusCounts(online = 1, offline = 1, unknown = 2), counts)
        assertEquals("FUERA DE LÍNEA · REPORTADO POR EL ROUTER", offline.statusDescription())
        assertFalse(offline.statusDescription().contains("ACTIVO"))
    }

    @Test
    fun conflictingExplicitStatusesBecomeUnknown() {
        val record = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.DHCP, "192.168.1.60", "AA:BB:CC:DD:EE:06", status = DeviceStatus.ONLINE),
                observation(DeviceDataSource.WLAN, "192.168.1.60", "AA:BB:CC:DD:EE:06", status = DeviceStatus.OFFLINE),
            ),
        ).single()

        assertEquals(DeviceStatus.UNKNOWN, record.status)
        assertEquals(Presence.UNKNOWN, record.presence)
    }

    @Test
    fun nonRouterStatusCannotOverrideUnknownRouterState() {
        val record = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.DHCP, "192.168.1.61", "AA:BB:CC:DD:EE:26"),
                observation(DeviceDataSource.MDNS, "192.168.1.61", "AA:BB:CC:DD:EE:26", status = DeviceStatus.ONLINE),
            ),
        ).single()

        assertEquals(DeviceStatus.UNKNOWN, record.status)
        assertEquals(Presence.RESPONDED, record.presence)
    }

    @Test
    fun ignoresRowsWithoutAnIpBecauseTheyCannotIdentifyACommonDeviceYet() {
        assertTrue(DeviceMerger.merge(listOf(observation(DeviceDataSource.WLAN, ip = null, mac = "AA:BB:CC:DD:EE:07"))).isEmpty())
    }

    @Test
    fun persistentIdentityRequiresNormalizedValidMacAndNeverFallsBackToIp() {
        val withMac = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.DHCP, "192.168.1.62", "aa:bb:cc:dd:ee:27")),
        ).single()
        val withoutMac = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.MDNS, "192.168.1.62", mac = null)),
        ).single()

        assertEquals("AA:BB:CC:DD:EE:27", withMac.stableIdentity())
        assertEquals(null, withoutMac.stableIdentity())
    }

    private fun observation(
        source: DeviceDataSource,
        ip: String? = "192.168.1.10",
        mac: String? = "AA:BB:CC:DD:EE:FF",
        name: String? = null,
        status: DeviceStatus? = null,
        time: Long = 1L,
    ) = DeviceObservation(
        source = source,
        ipAddress = ip,
        macAddress = mac,
        hostName = name,
        status = status,
        observedAtEpochMillis = time,
    )
}
